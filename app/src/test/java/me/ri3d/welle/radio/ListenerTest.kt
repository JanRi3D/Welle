package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** What those who listen to the radio's changes can rely on. */
class ListenerTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val told = bench.told

    @Test
    fun `it tells only what is different`() {
        radio.play(ONE)
        assertEquals(1, told.size)
        radio.play(ONE)
        bench.tuner.signal(0)
        bench.pass(3)
        assertEquals(1, told.size)
        bench.player.sounds()
        bench.player.sounds()
        assertEquals(2, told.size)
        bench.tuner.signal(3)
        bench.tuner.signal(3)
        assertEquals(3, told.size)
        assertSame(told.last(), radio.state)
    }

    @Test
    fun `nobody sees half a change`() {
        bench.hear(ONE)
        told.clear()
        radio.play(SALAD)
        // One change, although a station was closed, the tuner stopped and a stream opened.
        assertEquals(1, told.size)
        assertEquals(SALAD, told[0].station)
        assertEquals(Status.CONNECTING, told[0].status)
        assertEquals(0, told[0].signal)
        told.clear()
        radio.close()
        assertEquals(1, told.size)
    }

    @Test
    fun `a listener may answer with the next wish`() {
        val seen = ArrayList<Pair<Status, String?>>()
        radio.changes += { if (it.status == Status.TUNING && it.station == ONE) radio.play(DLF) }
        radio.changes += { seen += it.status to it.station?.name }
        radio.play(ONE)
        assertEquals(DLF, radio.state.station)
        // The second listener gets both, one after the other and in the right order.
        assertEquals(listOf(Status.TUNING to "radioeins", Status.TUNING to "Deutschlandfunk"), seen)
    }

    @Test
    fun `a listener that repeats itself does not go round in circles`() {
        var calls = 0
        radio.changes += {
            calls++
            check(calls < 100)
            radio.play(ONE)
            radio.search()
            radio.setScanMode(it.scan.mode)
        }
        radio.play(FRITZ)
        assertEquals(ONE, radio.state.station)
        assertTrue(calls <= 3)
    }

    @Test
    fun `the parts of the radio may answer at once`() {
        val bench = Bench(tuner = TunerState.NONE)
        bench.tuner.found = TunerState.READY
        bench.engine.start()
        bench.engine.play(ONE)
        assertEquals(ONE, bench.tuner.station)
        assertEquals(TunerState.READY, bench.state.tuner)
        assertFalse(bench.told.zipWithNext().any { (a, b) -> a == b })
    }

    @Test
    fun `a listener of the settings may call back, too`() {
        bench.prefs.changes += { name -> if (name == "paused") radio.pause() }
        radio.play(ONE)
        assertTrue(radio.state.on)
        radio.pause()
        assertFalse(radio.state.on)
        // The change of the setting came first and called for a pause, which then ended what play began.
        radio.play()
        assertFalse(radio.state.on)
        assertEquals(Status.PAUSED, radio.state.status)
    }
}
