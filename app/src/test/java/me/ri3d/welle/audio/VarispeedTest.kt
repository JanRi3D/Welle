package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class VarispeedTest {
    private val varispeed = Varispeed()
    private val into = Block()
    private var time = 0

    /** Runs [frames] of a sine through and returns the left channel. The right one is its mirror image. */
    private fun run(frames: Int, turn: Int, hz: Double, size: Int = 960): List<Short> {
        val out = ArrayList<Short>()
        val from = Block()
        var left = frames
        while (left > 0) {
            val n = minOf(left, size)
            from.reserve(n)
            from.frames = n
            from.rate = 48000
            for (i in 0 until n) {
                val sample = (20000 * sin(2 * PI * hz * time++ / 48000)).toInt().toShort()
                from.pcm[2 * i] = sample
                from.pcm[2 * i + 1] = (-sample).toShort()
            }
            varispeed.run(from, into, turn)
            for (i in 0 until into.frames) {
                out += into.pcm[2 * i]
                assertTrue(abs(into.pcm[2 * i] + into.pcm[2 * i + 1]) <= 1)
            }
            left -= n
        }
        return out
    }

    @Test
    fun `at the true speed every sample is the same`() {
        val out = run(10_000, 0, 1000.0, size = 623)
        for (i in 0 until out.size) assertEquals((20000 * sin(2 * PI * 1000 * i / 48000)).toInt().toShort(), out[i])
        assertTrue(out.size > 9980)
    }

    @Test
    fun `is a third of a percent faster or slower`() {
        run(1000, 0, 1000.0)
        assertEquals(334_000 * 334.0 / 335, run(334_000, 1, 1000.0).size.toDouble(), 20.0)
        assertEquals(334_000 * 334.0 / 333, run(334_000, -1, 1000.0).size.toDouble(), 20.0)
    }

    /** How far the sound is from the best sine of the changed pitch, in dB. */
    private fun distortion(out: List<Short>, hz: Double): Double {
        var worst = -200.0
        for (from in 0 until out.size - 4800 step 4800) {
            // A least squares fit of a sine and a cosine.
            var ss = 0.0; var cc = 0.0; var sc = 0.0; var xs = 0.0; var xc = 0.0; var xx = 0.0
            for (i in from until from + 4800) {
                val s = sin(2 * PI * hz * i / 48000)
                val c = sin(2 * PI * hz * i / 48000 + PI / 2)
                val x = out[i].toDouble()
                ss += s * s; cc += c * c; sc += s * c; xs += x * s; xc += x * c; xx += x * x
            }
            val det = ss * cc - sc * sc
            val a = (xs * cc - xc * sc) / det
            val b = (xc * ss - xs * sc) / det
            worst = maxOf(worst, 10 * log10((xx - a * xs - b * xc).coerceAtLeast(1.0) / xx))
        }
        return worst
    }

    @Test
    fun `stays clean up to the treble`() {
        for (hz in listOf(100.0, 1000.0, 5000.0, 10000.0, 14000.0)) {
            for (turn in listOf(1, -1)) {
                run(5000, turn, hz)
                val out = run(48_000, turn, hz)
                val found = distortion(out, hz * (334 + turn) / 334)
                assertTrue("$hz Hz, $turn: $found dB", found < -50)
            }
        }
    }

    @Test
    fun `changes the speed without a click`() {
        val hz = 500.0
        val steepest = 2 * PI * hz / 48000 * 20000
        val out = run(20_000, 0, hz) + run(20_123, 1, hz) + run(20_321, 0, hz) + run(20_000, -1, hz) + run(20_000, 1, hz) + run(5_000, 0, hz)
        for (i in 1 until out.size) assertTrue("$i", abs(out[i] - out[i - 1]) <= steepest * 1.01 + 2)
    }
}
