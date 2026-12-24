package me.ri3d.welle.radio

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTest {
    private val bench = Bench(tuner = TunerState.NONE)
    private val radio = bench.engine
    private val state get() = bench.state

    @Test
    fun `the start looks for the adapter once`() {
        assertFalse(state.searched)
        radio.start()
        radio.start()
        assertEquals(listOf("search"), bench.news())
        assertTrue(state.searched)
        radio.search()
        assertEquals(listOf("search"), bench.news())
    }

    @Test
    fun `the start does not look for the adapter if the listener does not want that`() {
        bench.prefs.searchAtStart = false
        radio.start()
        bench.prefs.searchAtStart = true
        radio.start()
        assertEquals(emptyList<String>(), bench.news())
        assertFalse(state.searched)
        radio.search()
        assertTrue(state.searched)
        assertEquals(listOf("search"), bench.news())
    }

    @Test
    fun `web radio does not need the adapter`() {
        bench.prefs.searchAtStart = false
        radio.start()
        radio.play(SALAD)
        assertFalse(bench.news().contains("search"))
        assertFalse(state.searched)
    }

    @Test
    fun `close gives everything back`() {
        bench.tuner.found = TunerState.READY
        radio.start()
        bench.hear(ONE)
        bench.news()
        radio.close()
        assertEquals(listOf("stop", "close", "let go", "release"), bench.news())
        assertFalse(state.on)
        assertEquals(Status.NONE, state.status)
        assertFalse(bench.prefs.paused)
        assertFalse(state.searched)
        assertEquals(TunerState.NONE, state.tuner)
        assertEquals(0, state.signal)
        assertEquals(ONE, state.station)
        assertEquals(0, bench.loop.waiting)

        // Welle is opened again, while its process is still there.
        radio.start()
        radio.play()
        assertEquals("tune radioeins 194064", bench.news().last())
        assertTrue(state.on)
    }

    @Test
    fun `close leaves a pause a pause`() {
        radio.play(SALAD)
        radio.pause()
        radio.close()
        assertEquals(Status.PAUSED, state.status)
        assertTrue(bench.prefs.paused)
    }

    @Test
    fun `what comes after close is ignored`() {
        bench.tuner.found = TunerState.READY
        radio.play(ONE)
        radio.close()
        val before = state
        bench.news()
        bench.player.sounds()
        bench.player.listener!!.filling(50)
        bench.player.listener!!.text(RadioText("Late"))
        bench.player.listener!!.undecodable()
        bench.tuner.signal(3)
        bench.tuner.news(ONE.sid, true)
        bench.tuner.listener!!.found(ONE)
        bench.tuner.listener!!.scanDone()
        bench.pass(300)
        assertEquals(before, state)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `close twice`() {
        radio.play(SALAD)
        radio.close()
        val before = state
        radio.close()
        assertEquals(before, state)
    }

    @Test
    fun `the state of the adapter is told`() {
        for (tuner in TunerState.values()) {
            bench.tuner.becomes(tuner)
            assertEquals(tuner, state.tuner)
        }
        assertFalse(state.on)
        assertFalse(bench.news().any { it.startsWith("tune") })
    }
}
