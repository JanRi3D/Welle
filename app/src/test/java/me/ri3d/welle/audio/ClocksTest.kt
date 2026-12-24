package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClocksTest {
    private fun DecoderClock.give(tapeUs: Long, frameUs: Long) = next.also { put(tapeUs, frameUs) }

    @Test
    fun `counts on when the position wraps around`() {
        val played = PlayedFrames()
        assertEquals(0, played.read(0))
        assertEquals(2_000_000_000, played.read(2_000_000_000))
        // 2^31 - 1 is followed by -2^31, and -1 by 0.
        assertEquals(2_147_483_647, played.read(Int.MAX_VALUE))
        assertEquals(2_147_483_648, played.read(Int.MIN_VALUE))
        assertEquals(4_294_967_295, played.read(-1))
        assertEquals(4_294_967_296 + 480, played.read(480))
    }

    @Test
    fun `a position that goes back changes nothing`() {
        val played = PlayedFrames()
        played.read(1000)
        assertEquals(1000, played.read(990))
        assertEquals(1000, played.read(0))
        assertEquals(1010, played.read(1010))
    }

    @Test
    fun `knows the time on the tape of every frame in the speaker`() {
        val marks = Marks()
        assertNull(marks.timeAt(0, 48000))
        marks.add(0, 5_000_000)
        marks.add(960, 5_020_000)
        // The listener went somewhere else, and the frames go on.
        marks.add(1920, 90_000_000)
        assertEquals(5_000_000L, marks.timeAt(0, 48000))
        assertEquals(5_010_000L, marks.timeAt(480, 48000))
        assertEquals(5_020_000L, marks.timeAt(960, 48000))
        assertEquals(90_000_000L, marks.timeAt(1920, 48000))
        assertEquals(90_010_000L, marks.timeAt(2400, 48000))
    }

    @Test
    fun `marks last for hours`() {
        val marks = Marks()
        for (i in 0L until 500_000L) marks.add(i * 960, i * 20_000)
        assertEquals(499_990 * 20_000L + 10_000, marks.timeAt(499_990 * 960L + 480, 48000))
    }

    @Test
    fun `the decoder passes the time on`() {
        val clock = DecoderClock()
        val first = clock.give(7_000_000, 24_000)
        val second = clock.give(7_024_000, 24_000)
        assertEquals(0, first)
        assertEquals(24_000, second)
        assertEquals(7_000_000L, clock.take(first, 24_000))
        assertEquals(7_024_000L, clock.take(second, 24_000))
    }

    @Test
    fun `a jump back in time does not confuse the decoder`() {
        val clock = DecoderClock()
        clock.give(7_000_000, 24_000)
        val inside = clock.give(7_024_000, 24_000)
        assertEquals(7_000_000L, clock.take(0, 24_000))
        clock.forget()
        val after = clock.give(1_000_000, 24_000)
        assertEquals("time only runs forward", 48_000, after)
        assertNull("was in the decoder before the jump", clock.take(inside, 24_000))
        assertEquals(1_000_000L, clock.take(after, 24_000))
    }

    @Test
    fun `a frame the decoder left out does not shift the rest`() {
        val clock = DecoderClock()
        val times = List(4) { clock.give(it * 24_000L, 24_000) }
        assertEquals(0L, clock.take(times[0], 24_000))
        assertEquals(48_000L, clock.take(times[2], 24_000))
        assertEquals(72_000L, clock.take(times[3], 24_000))
    }

    @Test
    fun `a decoder without a sense of time`() {
        val clock = DecoderClock()
        repeat(5) { clock.give(1_000_000 + it * 24_000L, 24_000) }
        for (i in 0 until 5) assertEquals(1_000_000 + i * 24_000L, clock.take(0, 24_000))
        val invented = DecoderClock()
        repeat(5) { invented.put(1_000_000 + it * 24_000L, 24_000) }
        for (i in 0 until 5) assertEquals(1_000_000 + i * 24_000L, invented.take(9_999_999_999, 24_000))
    }
}
