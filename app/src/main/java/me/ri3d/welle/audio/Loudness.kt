package me.ri3d.welle.audio

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/**
 * How loud a programme is in the long run, in LUFS as ITU-R BS.1770 defines it. Pauses and quiet passages
 * between loud ones do not count, so nothing gets louder only because somebody takes a breath.
 */
internal class Loudness {
    private val recent = FloatArray(4)
    private var seen = 0
    private var top = SILENCE
    private var mean = 0f

    /** How many tenths of a second were counted, up to the number the mean goes back. */
    var counted = 0
        private set

    val level get() = if (counted == 0) SILENCE else toLufs(mean)

    /** What was measured is only a first guess for what comes, because this is another programme. */
    fun restart() {
        counted = 0
        seen = 0
        top = SILENCE
    }

    /** Takes the weighted power of the next tenth of a second. */
    fun add(power: Float) {
        recent[seen++ and 3] = power
        if (seen < 4) return
        val now = (recent[0] + recent[1] + recent[2] + recent[3]) / 4
        val lufs = toLufs(now)
        top = max(lufs, top - FADE)
        if (lufs < FLOOR || lufs < top - GATE) return
        counted = min(counted + 1, MEMORY)
        // A programme that gets louder is noticed sooner than one that gets quieter.
        mean += (now - mean) / if (now > mean) min(counted, MEMORY / 3) else counted
    }

    companion object {
        const val SILENCE = -100f

        /** Quieter than this is nothing. */
        private const val FLOOR = -50f

        /** So much quieter than the loudest of the last seconds is a pause. */
        private const val GATE = 10f

        /** How fast the loudest second is forgotten, in dB per tenth of a second. */
        private const val FADE = 0.1f

        /** The mean goes back this many tenths of a second. */
        private const val MEMORY = 200

        /** Mean square of both channels together to LUFS. */
        fun toLufs(power: Float) = if (power <= 1e-10f) SILENCE else 10 * log10(power) - 0.691f
        fun toPower(lufs: Float) = 10f.pow((lufs + 0.691f) / 10)
    }
}

/** The filter of BS.1770 for one sample rate: a little more treble, no rumble. */
internal class Weighting(rate: Int) {
    // The shelf is a biquad, the high pass is the same first order filter twice.
    val b0: Float
    val b1: Float
    val b2: Float
    val a1: Float
    val a2: Float
    val pole: Float

    init {
        val k = tan(PI * 1681.974450955533 / rate)
        val q = 0.7071752369554196
        val high = 10.0.pow(3.999843853973347 / 20)
        val band = high.pow(0.4996667741545416)
        val a0 = 1 + k / q + k * k
        b0 = ((high + band * k / q + k * k) / a0).toFloat()
        b1 = (2 * (k * k - high) / a0).toFloat()
        b2 = ((high - band * k / q + k * k) / a0).toFloat()
        a1 = (2 * (k * k - 1) / a0).toFloat()
        a2 = ((1 - k / q + k * k) / a0).toFloat()
        val low = tan(PI * 38.13547087602444 / rate)
        pole = ((1 - low) / (1 + low)).toFloat()
    }
}
