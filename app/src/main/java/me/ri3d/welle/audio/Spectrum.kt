package me.ri3d.welle.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The bars of what is heard now. The [Deck] puts in what it writes to the speaker, which is heard some time
 * later, and tells where the ear is; the main thread reads the bars.
 */
internal class Spectrum(private val now: () -> Long) {
    // The sound of the last second, as one channel. Its frames have the numbers of the speaker.
    private val ring = ShortArray(RING)
    private var written = 0L

    private var isOn = false
    private var rate = 0
    private var heard = 0L
    private var heardAt = 0L

    private val fourier = Fourier(SIZE)
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * (it + 0.5) / SIZE)).toFloat() / 32768 }
    private val bands = Array(BARS) { Band(LOWEST * STEP.pow(it), LOWEST * STEP.pow(it + 1)) }
    private var bandRate = 0
    private val bars = FloatArray(BARS)
    private var top = QUIET
    private var readAt = 0L

    // For the deck

    /** Another speaker starts to count its frames from 0. */
    fun begin(rate: Int) = synchronized(this) {
        isOn = false
        this.rate = rate
        written = 0
        ring.fill(0)
    }

    fun write(block: Block, from: Int, count: Int) {
        val pcm = block.pcm
        var i = 2 * from
        var to = written.toInt()
        for (n in 0 until count) {
            ring[to++ and RING - 1] = ((pcm[i] + pcm[i + 1]) shr 1).toShort()
            i += 2
        }
        written += count
    }

    /** This frame is heard at this moment. */
    fun hear(frame: Long) = synchronized(this) {
        heard = frame
        heardAt = now()
        isOn = true
    }

    fun stop() = synchronized(this) {
        isOn = false
    }

    // For the main thread

    /** Fills in 24 bars from 0 to 1; false and zeros while it is silent. */
    fun read(into: FloatArray): Boolean {
        val time = now()
        val frame: Long
        val rate: Int
        synchronized(this) {
            rate = this.rate
            frame = heard + (time - heardAt).coerceIn(0, LONGEST) * rate / 1000
            if (!isOn) {
                bars.fill(0f)
                into.fill(0f)
                return false
            }
        }
        if (rate != bandRate) {
            bandRate = rate
            for (band in bands) band.fit(rate)
        }
        listen(frame)
        show(time)
        for (i in 0 until min(into.size, BARS)) into[i] = bars[i]
        return true
    }

    /**
     * Transforms the sound around a frame. The real part is a short piece, good for the treble; the imaginary
     * part is one four times as long at a quarter of the rate, which can tell deep tones apart.
     */
    private fun listen(frame: Long) {
        val ring = ring
        val real = fourier.real
        val imaginary = fourier.imaginary
        val order = fourier.order
        var short = (frame - SIZE / 2).toInt()
        var long = (frame - SIZE * 2).toInt()
        for (i in 0 until SIZE) {
            val weight = window[i]
            val to = order[i]
            real[to] = ring[short++ and RING - 1] * weight
            val four = ring[long and RING - 1] + ring[long + 1 and RING - 1] + ring[long + 2 and RING - 1] + ring[long + 3 and RING - 1]
            imaginary[to] = four * 0.25f * weight
            long += 4
        }
        fourier.run()
    }

    private fun show(time: Long) {
        val passed = (time - readAt).coerceIn(0, 250).toFloat()
        readAt = time
        val up = 1 - exp(-passed / RISE)
        val down = 1 - exp(-passed / FALL)
        var loudest = QUIET
        for (band in bands) {
            val power = band.power(fourier)
            band.level = if (power <= 1e-12f) SILENT else DECIBEL * ln(power) + band.lift
            loudest = max(loudest, band.level)
        }
        // The loudest bar of the last seconds nearly fills the height, whatever the station does.
        top += (loudest - top) * (if (loudest > top) up else 1 - exp(-passed / FORGET))
        for (i in 0 until BARS) {
            val height = (0.95f + (bands[i].level - top) * (0.85f / RANGE)).coerceIn(0f, 1f)
            bars[i] += (height - bars[i]) * (if (height > bars[i]) up else down)
        }
    }

    /** One bar: which part of the transform belongs to it. */
    private class Band(private val fromHz: Double, private val toHz: Double) {
        /** Music gets weaker towards the treble; this evens it out. */
        val lift = (LIFT * max(0.0, ln(fromHz / 200) / ln(2.0))).toFloat()
        var level = 0f

        private var isLong = false
        private var first = 0
        private var last = -1
        private var firstPart = 0f
        private var lastPart = 0f

        fun fit(rate: Int) {
            isLong = fromHz < SPLIT
            val width = rate.toDouble() / SIZE / (if (isLong) 4 else 1)
            // Bin k covers the frequencies from k - 0.5 to k + 0.5.
            val from = fromHz / width + 0.5
            val to = min(toHz / width + 0.5, SIZE / 2.0)
            first = from.toInt()
            last = to.toInt()
            firstPart = (1 - (from - first)).toFloat()
            lastPart = (to - last).toFloat()
            if (first == last) firstPart = (to - from).toFloat()
            if (from >= to) last = -1
        }

        /** 1 is a tone as loud as can be. */
        fun power(fourier: Fourier): Float {
            var sum = 0f
            for (k in first..last) {
                val part = if (k == first) firstPart else if (k == last) lastPart else 1f
                sum += part * (if (isLong) fourier.imaginaryPower(k) else fourier.realPower(k))
            }
            return sum * (16f / 1.5f / SIZE / SIZE)
        }
    }

    private companion object {
        const val BARS = 24
        const val SIZE = 1024
        const val RING = 65_536

        /** From 50 Hz to 16 kHz. */
        const val LOWEST = 50.0
        val STEP = 320.0.pow(1.0 / BARS)

        /** Below this the long piece is used. */
        const val SPLIT = 600.0

        /** The deck tells where the ear is more often than this, in ms. */
        const val LONGEST = 400L

        const val DECIBEL = 4.3429448f
        const val SILENT = -120f

        /** The top never sinks below this many dB, so that silence does not look like music. */
        const val QUIET = -50f

        /** dB per octave above 200 Hz. */
        const val LIFT = 2.0

        /** dB from a low bar to a high one. */
        const val RANGE = 35f

        // Milliseconds.
        const val RISE = 25f
        const val FALL = 160f
        const val FORGET = 4000f
    }
}

/** A fast Fourier transform of a fixed length for two real signals at once, one in each part. */
internal class Fourier(private val size: Int) {
    val real = FloatArray(size)
    val imaginary = FloatArray(size)

    /** Where each value of the signal has to be put. */
    val order = IntArray(size)

    private val cosines = FloatArray(size / 2) { cos(2 * PI * it / size).toFloat() }
    private val sines = FloatArray(size / 2) { -sin(2 * PI * it / size).toFloat() }

    init {
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) order[i] = Integer.reverse(i) ushr 32 - bits
    }

    fun run() {
        val real = real
        val imaginary = imaginary
        var half = 1
        while (half < size) {
            val stride = size / 2 / half
            var w = 0
            for (k in 0 until half) {
                val c = cosines[w]
                val s = sines[w]
                w += stride
                var a = k
                while (a < size) {
                    val b = a + half
                    val r = real[b] * c - imaginary[b] * s
                    val i = real[b] * s + imaginary[b] * c
                    real[b] = real[a] - r
                    imaginary[b] = imaginary[a] - i
                    real[a] += r
                    imaginary[a] += i
                    a = b + half
                }
            }
            half *= 2
        }
    }

    /** The power of the signal in the real part, for one frequency from 0 to half the size. */
    fun realPower(k: Int): Float {
        val mirror = size - k and size - 1
        val r = real[k] + real[mirror]
        val i = imaginary[k] - imaginary[mirror]
        return (r * r + i * i) * 0.25f
    }

    /** The same for the signal in the imaginary part. */
    fun imaginaryPower(k: Int): Float {
        val mirror = size - k and size - 1
        val r = imaginary[k] + imaginary[mirror]
        val i = real[mirror] - real[k]
        return (r * r + i * i) * 0.25f
    }
}
