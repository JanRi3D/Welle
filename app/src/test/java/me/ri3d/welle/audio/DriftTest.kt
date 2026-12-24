package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DriftTest {
    private val drift = Drift()
    private var now = 0L

    /**
     * Plays for some hours a station whose clock is off by [ppm], in portions of [portionMs]. Returns the least and
     * the most that waited in the last half, in ms.
     */
    private fun play(hours: Int, ppm: Double, waitingMs: Double, portionMs: Int = 120): Pair<Double, Double> {
        var waiting = waitingMs
        var least = Double.MAX_VALUE
        var most = 0.0
        drift.start(now)
        val end = now + hours * 3_600_000L
        val half = now + hours * 1_800_000L
        while (now < end) {
            now += 100
            waiting += 100 * (1 + ppm / 1e6) - 100 * (1 + drift.turn / 334.0)
            val came = (waiting - now % portionMs).coerceAtLeast(0.0)
            drift.see(now, (came * 1000).toLong())
            if (now > half) {
                least = minOf(least, waiting)
                most = maxOf(most, waiting)
            }
        }
        return least to most
    }

    @Test
    fun `equal clocks need nothing`() {
        drift.start(0)
        for (i in 0 until 36_000) {
            now += 100
            drift.see(now, 1_000_000L - now % 120 * 1000)
            assertEquals(0, drift.turn)
        }
    }

    @Test
    fun `a slow station does not run dry`() {
        val (least, most) = play(12, ppm = -100.0, waitingMs = 1000.0)
        assertTrue("$least..$most", least > 700 && most < 1200)
    }

    @Test
    fun `a fast station does not come later and later`() {
        val (least, most) = play(24, ppm = 100.0, waitingMs = 1000.0)
        assertTrue("$least..$most", least > 700 && most < 2300)
    }

    @Test
    fun `clocks that are far apart`() {
        val (least, _) = play(6, ppm = -2000.0, waitingMs = 600.0)
        assertTrue("$least", least > 200)
        val (_, most) = play(6, ppm = 2000.0, waitingMs = 600.0)
        assertTrue("$most", most < 2000)
    }

    @Test
    fun `a stream in segments is left alone`() {
        val (least, most) = play(12, ppm = 0.0, waitingMs = 15_000.0, portionMs = 10_000)
        assertEquals(least, most, 1500.0)
        assertTrue(abs(least - 15_000) < 1500)
    }

    @Test
    fun `the burst of a web server is no reason to hurry`() {
        drift.start(0)
        var waiting = 3000.0
        while (now < 3_600_000) {
            now += 100
            if (now in 1000..5000) waiting += 200 // 8 s more than was played
            drift.see(now, (waiting * 1000).toLong())
            assertEquals(0, drift.turn)
            assertEquals(0, drift.excessUs)
        }
    }

    @Test
    fun `a hole soon after the start does not count as usual`() {
        drift.start(0)
        while (now < 3_600_000) {
            now += 100
            // Nobody heard it, for the reserve was large enough.
            val waiting = if (now in 40_000..43_000) 4000 - (now - 40_000) else 4000
            drift.see(now, waiting * 1000)
            if (now > 120_000) assertEquals("$now", 0, drift.turn)
            assertEquals(0, drift.excessUs)
        }
    }

    @Test
    fun `far too much is said once and is gone after settling`() {
        drift.start(0)
        while (now < 100_000) {
            now += 100
            drift.see(now, 1_000_000)
        }
        while (now < 200_000) {
            now += 100
            drift.see(now, 21_000_000)
        }
        assertEquals(20_000_000, drift.excessUs)
        assertEquals(0, drift.turn)
        drift.settle(now)
        assertEquals(0, drift.excessUs)
        while (now < 400_000) {
            now += 100
            drift.see(now, 1_000_000)
            assertEquals(0, drift.excessUs)
        }
    }
}
