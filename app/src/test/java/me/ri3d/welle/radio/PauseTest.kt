package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import me.ri3d.welle.system.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state

    @Test
    fun `the antenna fills the memory during a pause`() {
        bench.hear()
        bench.news()
        radio.pause()
        assertEquals(listOf("pause", "let go"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        assertFalse(state.on)
        assertTrue(bench.prefs.paused)
        assertEquals(ONE, bench.tuner.station)

        bench.player.behind = 90
        bench.player.isFull = true
        bench.pass(5)
        assertEquals(emptyList<String>(), bench.news())
        radio.play()
        assertEquals(listOf("ask", "play"), bench.news())
        assertEquals(Status.NONE, state.status)
        assertTrue(state.on)
        assertFalse(bench.prefs.paused)
        assertEquals(90, state.behind)
    }

    @Test
    fun `a web station loads until the memory is full`() {
        bench.surf()
        bench.news()
        radio.pause()
        bench.pass(30)
        assertEquals(listOf("pause", "let go"), bench.news())
        assertFalse(bench.web.hold)
        bench.player.isFull = true
        bench.pass(1)
        assertTrue(bench.web.hold)
        assertEquals(listOf("hold"), bench.news())
        bench.pass(30)
        assertEquals(emptyList<String>(), bench.news())

        bench.player.isFull = false
        radio.play()
        assertFalse(bench.web.hold)
        assertEquals(listOf("ask", "go on", "play"), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `without a memory the radio lets go and starts live`() {
        bench.prefs.goBack = 0
        bench.hear()
        bench.news()
        radio.pause()
        assertEquals(listOf("stop", "close", "let go"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertEquals(listOf("ask", "open 0 s 600 ms", "tune radioeins 194064"), bench.news())

        radio.play(SALAD)
        bench.news()
        radio.pause()
        assertEquals(listOf("web close", "close", "let go"), bench.news())
    }

    @Test
    fun `switching the memory off counts from the next play on`() {
        bench.hear()
        radio.pause()
        bench.news()
        bench.prefs.goBack = 0
        bench.pass(3)
        assertEquals(listOf("keep 0 s"), bench.news())
        assertEquals(ONE, bench.tuner.station)
        radio.play()
        assertEquals(listOf("ask", "open 0 s 600 ms", "tune radioeins 194064"), bench.news())
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `switching the memory on counts at once`() {
        bench.prefs.goBack = 0
        bench.hear()
        bench.news()
        bench.prefs.goBack = 5
        assertEquals(listOf("keep 300 s"), bench.news())
        bench.player.kept = 40
        radio.back()
        assertEquals(30, state.behind)
        assertEquals(40, state.kept)
        radio.pause()
        assertEquals(listOf("back 30", "pause", "let go"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertEquals(listOf("ask", "play"), bench.news())
    }

    @Test
    fun `whoever switches the memory off is live again`() {
        bench.hear()
        radio.back()
        bench.news()
        bench.prefs.goBack = 0
        assertEquals(listOf("keep 0 s", "live"), bench.news())
        assertEquals(0, state.behind)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the main button pauses and goes on`() {
        radio.toggle()
        assertTrue(state.on)
        bench.player.sounds()
        radio.toggle()
        assertFalse(state.on)
        assertEquals(Status.PAUSED, state.status)
        radio.toggle()
        assertTrue(state.on)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the main button takes the sound back from another app`() {
        bench.prefs.closeForOthers = false
        bench.hear()
        bench.focus.becomes(Focus.GONE)
        assertEquals(Status.MUTED, state.status)
        bench.news()
        radio.toggle()
        assertEquals(listOf("ask"), bench.news())
        assertEquals(Status.NONE, state.status)
        assertTrue(state.on)
        radio.toggle()
        assertEquals(Status.PAUSED, state.status)
    }

    @Test
    fun `pausing a second time changes nothing`() {
        bench.hear()
        radio.pause()
        val before = state
        bench.news()
        radio.pause()
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(before, state)
    }

    @Test
    fun `a pause while nothing has played yet is remembered`() {
        radio.pause()
        assertEquals(Status.PAUSED, state.status)
        assertTrue(bench.prefs.paused)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `a pause during tuning keeps the station and does not look elsewhere`() {
        radio.play(Bench.FRITZ)
        radio.pause()
        bench.news()
        bench.pass(120)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.PAUSED, state.status)
        assertEquals(0, bench.online.questions.size)
        radio.play()
        assertEquals(Status.TUNING, state.status)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a pause in the middle of the search returns to the best frequency`() {
        radio.play(Bench.FRITZ)
        bench.pass(6)
        assertEquals(211648, bench.tuner.spot?.khz)
        radio.pause()
        assertEquals(194064, bench.tuner.spot?.khz)
        bench.news()
        bench.pass(120)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `the tuner goes and comes back during a pause`() {
        bench.hear()
        radio.pause()
        bench.tuner.becomes(TunerState.LOST)
        assertEquals(Status.PAUSED, state.status)
        bench.pass(20)
        bench.news()
        // The memory goes on filling up.
        bench.tuner.becomes(TunerState.READY)
        assertEquals(listOf("tune radioeins 194064"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a tuner that comes back does not play for nobody`() {
        bench.prefs.goBack = 0
        bench.hear()
        bench.tuner.becomes(TunerState.LOST)
        bench.news()
        radio.pause()
        // It would go on with the station by itself.
        assertEquals(listOf("stop", "close", "let go"), bench.news())
        bench.tuner.becomes(TunerState.READY)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `a stream that failed during a pause is opened again by play`() {
        bench.surf()
        radio.pause()
        bench.web.ear!!.failed()
        bench.news()
        bench.pass(300)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertEquals(listOf("ask", "web http://ice.example/salad MEDIUM", "play"), bench.news())
        // The memory still has sound.
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `back and live`() {
        bench.hear()
        bench.player.kept = 200
        bench.news()
        radio.back()
        assertEquals(listOf("back 30"), bench.news())
        assertEquals(30, state.behind)
        assertEquals(200, state.kept)
        radio.back()
        assertEquals(60, state.behind)
        radio.live()
        assertEquals(0, state.behind)
        assertTrue(state.on)
    }

    @Test
    fun `going back during a pause does not end it`() {
        bench.hear()
        radio.pause()
        bench.news()
        radio.back()
        assertEquals(listOf("back 30"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        assertFalse(state.on)
        assertEquals(30, state.behind)
    }

    @Test
    fun `live ends a pause`() {
        bench.hear()
        radio.pause()
        bench.player.behind = 100
        bench.news()
        radio.live()
        assertEquals(listOf("live", "ask", "play"), bench.news())
        assertEquals(0, state.behind)
        assertTrue(state.on)
        assertFalse(bench.prefs.paused)
    }

    @Test
    fun `live after a stream stopped loading starts anew`() {
        bench.surf()
        radio.pause()
        bench.player.isFull = true
        bench.pass(1)
        bench.news()
        radio.live()
        // What came between the full memory and now was never loaded.
        assertEquals(listOf("web close", "go on", "close", "ask", "open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertFalse(bench.web.hold)
        assertEquals(Status.CONNECTING, state.status)
    }

    @Test
    fun `going back when the radio is off does nothing`() {
        radio.back()
        assertEquals(emptyList<String>(), bench.news())
        assertFalse(state.on)
    }

    @Test
    fun `live when the radio is off plays`() {
        radio.live()
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `the player is asked where it is every second only while that matters`() {
        bench.hear()
        bench.player.kept = 5
        bench.pass(9)
        assertEquals(0, state.kept)
        bench.pass(1)
        assertEquals(5, state.kept)
        radio.back()
        bench.player.kept = 40
        bench.pass(1)
        assertEquals(40, state.kept)
        bench.player.behind = 0
        bench.pass(1)
        bench.player.kept = 50
        bench.pass(9)
        assertEquals(40, state.kept)
        bench.pass(1)
        assertEquals(50, state.kept)
        radio.pause()
        for (second in 1..5) {
            bench.player.behind = second
            bench.pass(1)
            assertEquals(second, state.behind)
        }
    }

    @Test
    fun `without a memory there is nothing to go back to`() {
        bench.prefs.goBack = 0
        bench.hear()
        bench.player.kept = 1
        bench.pass(30)
        assertEquals(0, state.kept)
    }

    @Test
    fun `nothing is done any more when the radio is off`() {
        bench.surf()
        radio.close()
        bench.pass(1)
        assertEquals(0, bench.loop.waiting)
    }

    @Test
    fun `another station during a pause plays`() {
        bench.hear()
        radio.pause()
        bench.news()
        radio.play(DLF)
        assertEquals(listOf("ask", "open 600 s 600 ms", "tune Deutschlandfunk 178352"), bench.news())
        assertTrue(state.on)
        assertFalse(bench.prefs.paused)
    }

    @Test
    fun `it stays silent after a start if it was paused`() {
        val prefs = Prefs(Prefs.Memory(mapOf("paused" to "true")))
        val bench = Bench(prefs)
        assertEquals(Status.PAUSED, bench.state.status)
        bench.engine.toggle()
        assertTrue(bench.state.on)
    }
}
