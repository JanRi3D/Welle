package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class SpectrumTest {
    private var now = 5000L
    private var spectrum = Spectrum { now }
    private val bars = FloatArray(24)

    private fun put(rate: Int, seconds: Double, wave: (Double) -> Double) {
        val block = Block()
        block.reserve(1000)
        block.rate = rate
        block.frames = 1000
        repeat((seconds * rate / 1000).toInt()) { n ->
            for (i in 0 until 1000) {
                val sample = (wave((n * 1000 + i) / rate.toDouble()) * 32767).toInt().toShort()
                block.pcm[2 * i] = sample
                block.pcm[2 * i + 1] = sample
            }
            spectrum.write(block, 0, 1000)
        }
    }

    /** Looks for a third of a second at what is heard from a frame on. */
    private fun look(rate: Int, frame: Long) {
        for (i in 0 until 10) {
            if (i % 3 == 0) spectrum.hear(frame + i * 33 * rate / 1000)
            assertTrue(spectrum.read(bars))
            now += 33
        }
    }

    private fun middle(bar: Int) = 50 * 320.0.pow((bar + 0.5) / 24)

    @Test
    fun `a tone fills its own bar`() {
        for (rate in listOf(48000, 44100, 32000)) {
            for (bar in 0 until 24) {
                val hz = middle(bar)
                if (hz > rate * 0.47) continue
                spectrum = Spectrum { now }
                spectrum.begin(rate)
                put(rate, 0.8) { 0.3 * sin(2 * PI * hz * it) }
                look(rate, (rate * 0.2).toLong())
                assertEquals("$hz Hz at $rate", bar, bars.indices.maxBy { bars[it] })
                assertTrue("$hz Hz at $rate: ${bars[bar]}", bars[bar] > 0.8f)
                for (other in 0 until 24) if (other < bar - 2 || other > bar + 2) assertTrue("$hz Hz: $other is ${bars[other]}", bars[other] < 0.25f)
            }
        }
    }

    @Test
    fun `shows what is heard and not what is written`() {
        spectrum.begin(48000)
        put(48000, 0.5) { 0.3 * sin(2 * PI * middle(5) * it) }
        put(48000, 0.5) { 0.3 * sin(2 * PI * middle(18) * it) }
        look(48000, 2400)
        assertEquals(5, bars.indices.maxBy { bars[it] })
        look(48000, 28_800)
        assertEquals(18, bars.indices.maxBy { bars[it] })
    }

    @Test
    fun `music moves between the ends`() {
        // Like music: several voices that come and go, weaker towards the treble.
        val random = Random(5)
        val voices = List(30) { Triple(50 * 300.0.pow(random.nextDouble()), random.nextDouble() * 6, 0.5 + random.nextDouble() * 3) }
        val least = FloatArray(24) { 1f }
        val most = FloatArray(24)
        spectrum.begin(48000)
        val block = Block()
        block.rate = 48000
        block.frames = 1600
        block.reserve(1600)
        for (n in 0 until 270) {
            for (i in 0 until 1600) {
                val t = (n * 1600 + i) / 48000.0
                var sum = 0.0
                for ((hz, phase, speed) in voices) sum += sin(2 * PI * hz * t) * (0.5 + 0.5 * sin(phase + speed * t)).pow(2) / sqrt(hz / 50)
                val sample = (sum * 3500).toInt().coerceIn(-32768, 32767).toShort()
                block.pcm[2 * i] = sample
                block.pcm[2 * i + 1] = sample
            }
            spectrum.write(block, 0, 1600)
            if (n < 6) continue
            spectrum.hear((n - 5) * 1600L)
            assertTrue(spectrum.read(bars))
            now += 33
            if (n > 90) for (i in 0 until 24) {
                least[i] = minOf(least[i], bars[i])
                most[i] = maxOf(most[i], bars[i])
            }
        }
        assertTrue(bars.all { it in 0f..1f })
        assertTrue(most.toList().toString(), most.average() in 0.6..0.97)
        assertTrue(least.toList().toString(), least.average() < 0.45)
    }

    @Test
    fun `silence is false and zero`() {
        assertFalse(spectrum.read(bars))
        spectrum.begin(48000)
        put(48000, 1.0) { 0.3 * sin(2 * PI * 440 * it) }
        look(48000, 4800)
        assertTrue(bars.max() > 0.5f)
        spectrum.stop()
        assertFalse(spectrum.read(bars))
        assertEquals(0f, bars.max())
        // A silent station is not paused, but there is nothing to see.
        spectrum.begin(48000)
        put(48000, 1.0) { 0.0 }
        look(48000, 4800)
        assertEquals(0f, bars.max())
    }

    @Test
    fun `finds both signals of a transform`() {
        val fourier = Fourier(256)
        for (i in 0 until 256) {
            fourier.real[fourier.order[i]] = sin(2 * PI * 20 * i / 256).toFloat()
            fourier.imaginary[fourier.order[i]] = (0.5 * sin(2 * PI * 33 * i / 256)).toFloat()
        }
        fourier.run()
        for (k in 0..128) {
            assertEquals("$k", if (k == 20) 128f * 128 else 0f, fourier.realPower(k), 0.1f)
            assertEquals("$k", if (k == 33) 64f * 64 else 0f, fourier.imaginaryPower(k), 0.1f)
        }
    }
}
