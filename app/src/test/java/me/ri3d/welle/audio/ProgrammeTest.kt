package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgrammeTest {
    private val format = Format(Codec.AAC_960, 48000, 2, sbr = true) // 40 ms a frame
    private var now = 1000L
    private var sends = true
    private lateinit var programme: Programme
    private val second = 1_000_000L

    private fun open(keep: Int, reserveMs: Long = 1000) {
        programme = Programme(Tape(Long.MAX_VALUE, 24_000_000), keep, reserveMs * 1000) { now }
        programme.tape.format(format)
        // What a station sends while the reserve is collected.
        send(reserveMs.toInt() / 40)
    }

    private fun send(frames: Int) = repeat(frames) { programme.tape.frame(ByteArray(200)) }

    /** Time goes by: the station sends, and the listener hears unless the radio is paused or dry. */
    private fun pass(seconds: Int) = repeat(seconds * 25) {
        now += 40
        if (sends) send(1)
        if (!programme.isPaused && programme.placeUs + 40_000 <= programme.tape.endUs) {
            programme.heard(programme.placeUs + 40_000, programme.jumps)
        }
        programme.trim()
    }

    @Test
    fun `live is zero behind, whatever waits`() {
        open(600, reserveMs = 3000)
        send(250) // The burst of a web server.
        assertEquals(0, programme.behind)
        assertEquals(0, programme.kept)
        pass(10)
        assertTrue(programme.isLive)
        assertEquals(0, programme.behind)
        assertEquals(10, programme.kept)
        assertFalse(programme.isFull)
    }

    @Test
    fun `pause lets the station run ahead`() {
        open(600)
        pass(20)
        val place = programme.placeUs
        programme.pause()
        assertEquals(0, programme.behind)
        pass(15)
        assertEquals(15, programme.behind)
        assertEquals(35, programme.kept)
        programme.play()
        assertEquals("goes on where it stopped", place, programme.placeUs)
        assertEquals(0, programme.jumps)
        pass(10)
        assertEquals(15, programme.behind)
        assertFalse(programme.isLive)
        programme.live()
        assertTrue(programme.isLive)
        assertEquals(0, programme.behind)
        assertEquals(1, programme.jumps)
        assertEquals("as much waits as before", second, programme.tape.endUs - programme.placeUs)
    }

    @Test
    fun `goes back as far as there is something`() {
        open(600)
        pass(50)
        programme.back(30)
        assertEquals(30, programme.behind)
        assertEquals(50, programme.kept)
        programme.back(30)
        assertEquals(50, programme.behind)
        assertEquals(0L, programme.placeUs)
        val jumps = programme.jumps
        programme.back(30)
        assertEquals("nothing to jump to", jumps, programme.jumps)
        pass(5)
        assertEquals(50, programme.behind)
        assertEquals(55, programme.kept)
    }

    @Test
    fun `the memory can be made longer and shorter meanwhile`() {
        open(0)
        pass(60)
        programme.back(30)
        assertEquals("nothing was kept", 0, programme.behind)
        programme.keep(120)
        pass(60)
        assertEquals("from then on, and what was there anyway", 60.0, programme.kept.toDouble(), 9.0)
        programme.back(30)
        assertEquals(30, programme.behind)
        programme.live()
        pass(180)
        assertEquals(120, programme.kept)
        programme.keep(60)
        pass(1)
        assertEquals(60, programme.kept)
        programme.back(100)
        assertEquals(60, programme.behind)
    }

    @Test
    fun `the memory can be made longer during a pause`() {
        open(60)
        pass(60)
        programme.pause()
        pass(40)
        programme.keep(120)
        pass(60)
        assertFalse(programme.isFull)
        assertEquals(100, programme.behind)
        pass(40)
        assertTrue(programme.isFull)
    }

    @Test
    fun `goes back while paused`() {
        open(600)
        pass(100)
        programme.pause()
        pass(20)
        programme.back(30)
        assertEquals(50, programme.behind)
        assertTrue(programme.isPaused)
        programme.live()
        assertEquals(0, programme.behind)
        pass(3)
        assertEquals("time goes on while it is paused", 3, programme.behind)
        programme.play()
        assertEquals(3, programme.behind)
    }

    @Test
    fun `never keeps more than it should`() {
        open(60)
        pass(300)
        assertEquals(60, programme.kept)
        val held = programme.tape.endUs - programme.tape.oldestUs
        assertTrue("$held", held >= 60 * second && held < 70 * second)
        programme.back(1000)
        assertEquals(60, programme.behind)
    }

    @Test
    fun `with nothing to keep there is nothing to go back to`() {
        open(0)
        pass(100)
        assertEquals(0, programme.kept)
        programme.back(30)
        assertEquals(0, programme.behind)
        assertTrue(programme.isLive)
        assertTrue(programme.tape.endUs - programme.tape.oldestUs < 9 * second)
        programme.pause()
        pass(100)
        assertTrue(programme.isFull)
        assertTrue(programme.tape.endUs - programme.tape.oldestUs < 15 * second)
        programme.play()
        assertTrue(programme.isLive)
        assertEquals("as much waits as before", second, programme.tape.endUs - programme.placeUs)
        // A source that rested has nothing that is live.
        programme.pause()
        sends = false
        pass(100)
        programme.play()
        assertTrue(programme.isLive)
        assertEquals(programme.tape.endUs, programme.placeUs)
    }

    @Test
    fun `a long pause pushes the oldest out`() {
        open(60)
        pass(100)
        programme.pause()
        assertFalse("there is room for what comes", programme.isFull)
        pass(55)
        assertFalse(programme.isFull)
        val place = programme.placeUs
        pass(15)
        assertTrue(programme.isFull)
        pass(60)
        assertTrue(programme.tape.oldestUs > place)
        assertTrue("${programme.behind}", programme.behind in 60..70)
        assertTrue(programme.kept >= programme.behind)
        programme.play()
        assertEquals("goes on at the oldest second that is left", programme.tape.oldestUs, programme.placeUs)
        assertEquals(1, programme.jumps)
        assertFalse(programme.isFull)
    }

    @Test
    fun `a source that rests while the memory is full loses nothing`() {
        open(60)
        pass(100)
        val place = programme.placeUs
        programme.pause()
        while (!programme.isFull) pass(1)
        sends = false
        pass(3600)
        programme.play()
        assertEquals(place, programme.placeUs)
        val behind = programme.behind
        assertTrue("$behind", behind in 60..75)
        // It connects again after some seconds.
        pass(5)
        sends = true
        pass(20)
        assertEquals(behind.toDouble(), programme.behind.toDouble(), 6.0)
    }

    @Test
    fun `whoever is nearly live is live`() {
        open(600)
        pass(10)
        programme.pause()
        now += 300
        send(7)
        programme.play()
        assertTrue(programme.isLive)
    }

    @Test
    fun `without anything new the listener catches up with live`() {
        open(600)
        pass(60)
        programme.back(20)
        sends = false
        pass(30)
        assertTrue(programme.isLive)
        assertEquals(0, programme.behind)
        // Whatever comes then is live.
        sends = true
        send(25)
        pass(10)
        assertEquals(0, programme.behind)
    }

    @Test
    fun `live after a gap waits for the whole reserve`() {
        open(600, reserveMs = 3000)
        pass(60)
        programme.back(30)
        sends = false
        pass(10)
        programme.live()
        assertEquals(3 * second, programme.tape.endUs - programme.placeUs)
    }

    @Test
    fun `an interlude in a live programme`() {
        open(600)
        pass(60)
        programme.tape.isRecording = false
        val end = programme.tape.endUs
        send(100)
        now += 60_000
        programme.resume()
        assertTrue(programme.isLive)
        assertEquals("live goes on with what comes now", end, programme.placeUs)
        assertEquals(1, programme.jumps)
        send(25)
        assertEquals(end + second, programme.tape.endUs)
        programme.back(30)
        assertEquals("what was before is still there", 30, programme.behind)
    }

    @Test
    fun `an interlude in a paused programme`() {
        open(600)
        pass(60)
        programme.pause()
        pass(10)
        val place = programme.placeUs
        programme.tape.isRecording = false
        now += 60_000
        programme.resume()
        assertTrue(programme.isPaused)
        assertEquals(place, programme.placeUs)
        assertEquals(0, programme.jumps)
        assertTrue("${programme.behind}", programme.behind in 10..11)
    }

    @Test
    fun `another source goes on with the memory`() {
        open(600, reserveMs = 3000)
        pass(60)
        programme.pause()
        pass(100)
        val place = programme.placeUs
        val end = programme.tape.endUs
        programme.changeSource(second)
        assertEquals(1, programme.changes)
        assertEquals("nobody is led elsewhere", 0, programme.jumps)
        assertEquals(place, programme.placeUs)
        // What still waited for live is part of the memory now.
        assertEquals(103, programme.behind)
        pass(20)
        assertEquals(end + 20 * second, programme.tape.endUs)
        assertTrue("${programme.behind}", programme.behind in 121..123)
        programme.play()
        pass(10)
        assertTrue("${programme.behind}", programme.behind in 121..123)
        programme.live()
        // From now on the smaller reserve is enough.
        assertEquals(second, programme.tape.endUs - programme.placeUs)
        assertEquals(0, programme.behind)
    }

    @Test
    fun `what is heard does not undo a jump`() {
        open(600)
        pass(60)
        val before = programme.jumps
        programme.back(30)
        val target = programme.placeUs
        programme.heard(target + 30 * second, before)
        assertEquals(target, programme.placeUs)
        programme.heard(target + 40_000, programme.jumps)
        assertEquals(target + 40_000, programme.placeUs)
    }
}
