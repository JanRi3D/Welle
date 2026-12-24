package me.ri3d.welle.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class GapsTest {
    private val loop = FakeLoop()
    private val gaps = Gaps(loop)

    @Test
    fun `silence adds up to ten seconds at most`() {
        loop.pass(60_000)
        assertEquals("Nothing is known at the beginning", 0, gaps.lately)
        gaps.silence()
        loop.pass(3_000)
        assertEquals(3_000, gaps.lately)
        // Saying it again changes nothing.
        gaps.silence()
        loop.pass(3_000)
        assertEquals(6_000, gaps.lately)
        loop.pass(60_000)
        assertEquals(10_000, gaps.lately)
    }

    @Test
    fun `sound makes up for silence slowly`() {
        gaps.silence()
        loop.pass(4_000)
        gaps.sound()
        assertEquals(4_000, gaps.lately)
        loop.pass(8_000)
        assertEquals(3_000, gaps.lately)
        gaps.silence()
        loop.pass(2_000)
        assertEquals(5_000, gaps.lately)
        gaps.sound()
        loop.pass(40_000)
        assertEquals(0, gaps.lately)
        // There is no credit for good times.
        loop.pass(400_000)
        gaps.silence()
        loop.pass(1_000)
        assertEquals(1_000, gaps.lately)
    }

    @Test
    fun `a signal that is there half of the time comes to nothing`() {
        var seconds = 0
        while (gaps.lately < 5_000) {
            gaps.silence()
            loop.pass(500)
            gaps.sound()
            loop.pass(500)
            seconds++
        }
        assertEquals(12, seconds)
    }

    @Test
    fun `distrust is like long silence, whatever there is now`() {
        gaps.sound()
        gaps.distrust()
        assertEquals(10_000, gaps.lately)
        loop.pass(40_000)
        assertEquals(5_000, gaps.lately)
        gaps.silence()
        gaps.distrust()
        loop.pass(8_000)
        assertEquals(10_000, gaps.lately)
    }
}
