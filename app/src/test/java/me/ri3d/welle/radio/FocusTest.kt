package me.ri3d.welle.radio

import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import me.ri3d.welle.system.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state
    private val volume get() = Math.round(bench.player.volume * 100)

    @Test
    fun `it speaks softly while the navigation speaks`() {
        bench.prefs.volume = 80
        bench.prefs.volumeForOthers = 25
        bench.hear()
        assertEquals(80, volume)
        bench.focus.becomes(Focus.BRIEFLY_QUIET)
        assertEquals(20, volume)
        assertEquals(Status.NONE, state.status)
        bench.focus.becomes(Focus.FULL)
        assertEquals(80, volume)
    }

    @Test
    fun `it is silent while the navigation speaks if the listener wants that`() {
        bench.prefs.muteForOthers = true
        bench.hear()
        bench.focus.becomes(Focus.BRIEFLY_QUIET)
        assertEquals(0, volume)
        assertEquals(Status.MUTED, state.status)
        assertTrue(state.on)
        bench.focus.becomes(Focus.FULL)
        assertEquals(100, volume)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a phone call silences it`() {
        bench.hear()
        bench.news()
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        assertEquals(0, volume)
        assertEquals(Status.MUTED, state.status)
        assertTrue(state.on)
        bench.pass(600)
        bench.focus.becomes(Focus.FULL)
        assertEquals(100, volume)
        assertEquals(Status.NONE, state.status)
        // Nothing was closed or tuned in the meantime.
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `nobody pays for a stream during a long phone call`() {
        bench.surf()
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        bench.pass(59)
        assertFalse(bench.web.hold)
        bench.pass(1)
        assertTrue(bench.web.hold)
        assertEquals(Status.MUTED, state.status)
        bench.focus.becomes(Focus.FULL)
        assertFalse(bench.web.hold)
        // A short one costs less than a new beginning.
        bench.web.connects()
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        bench.pass(30)
        bench.focus.becomes(Focus.FULL)
        bench.pass(100)
        assertFalse(bench.web.hold)
    }

    @Test
    fun `a stream that begins during a phone call`() {
        bench.focus.isGranted = false
        radio.play(SALAD)
        bench.web.connects()
        assertEquals(Status.MUTED, state.status)
        bench.pass(61)
        assertTrue(bench.web.hold)
        bench.focus.isGranted = true
        bench.pass(10)
        assertFalse(bench.web.hold)
        bench.web.connects()
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        bench.pass(100)
        assertFalse(bench.web.hold)
    }

    @Test
    fun `another app closes the radio for good`() {
        bench.hear()
        bench.news()
        bench.focus.becomes(Focus.GONE)
        assertEquals(listOf("stop", "close", "let go"), bench.news())
        assertFalse(state.on)
        assertEquals(Status.MUTED, state.status)
        assertFalse(bench.prefs.paused)
        bench.pass(1000)
        assertEquals(emptyList<String>(), bench.news())
        radio.toggle()
        assertTrue(state.on)
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `another app only silences the radio if the listener wants that`() {
        bench.prefs.closeForOthers = false
        bench.surf()
        bench.news()
        bench.focus.becomes(Focus.GONE)
        assertEquals(0, volume)
        assertEquals(Status.MUTED, state.status)
        assertTrue(state.on)
        // It may be over soon. If it is not, a stream that nobody hears costs data for nothing.
        bench.pass(59)
        assertFalse(bench.web.hold)
        bench.pass(1)
        assertTrue(bench.web.hold)
        bench.player.sounds(false)
        assertEquals(Status.MUTED, state.status)

        bench.focus.becomes(Focus.FULL)
        assertFalse(bench.web.hold)
        assertEquals(100, volume)
        assertEquals(Status.CONNECTING, state.status)
        bench.web.connects()
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the listener goes on after another app let the stream stop`() {
        bench.prefs.closeForOthers = false
        bench.surf()
        bench.focus.becomes(Focus.GONE)
        bench.pass(100)
        assertTrue(bench.web.hold)
        radio.play()
        assertFalse(bench.web.hold)
        assertTrue(state.on)
        bench.pass(100)
        assertFalse(bench.web.hold)
    }

    @Test
    fun `another station while another app plays`() {
        bench.prefs.closeForOthers = false
        bench.surf()
        bench.focus.becomes(Focus.GONE)
        radio.play(ONE)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        assertEquals(100, volume)
        bench.pass(100)
        assertFalse(bench.web.hold)
    }

    @Test
    fun `the sound is refused during a phone call`() {
        bench.focus.isGranted = false
        radio.play(ONE)
        assertTrue(state.on)
        assertEquals(Status.MUTED, state.status)
        assertEquals(0, volume)
        bench.player.sounds()
        assertEquals(Status.MUTED, state.status)
        bench.focus.becomes(Focus.FULL)
        assertEquals(Status.NONE, state.status)
        assertEquals(100, volume)
    }

    @Test
    fun `a refusal is not the end`() {
        bench.focus.isGranted = false
        radio.play(ONE)
        bench.player.sounds()
        // Some devices tell the refusal as a loss, too. That must not close anything.
        bench.focus.becomes(Focus.GONE)
        assertTrue(state.on)
        assertEquals(Status.MUTED, state.status)
        bench.pass(25)
        assertEquals(3, bench.focus.requests)
        bench.focus.isGranted = true
        bench.pass(10)
        assertEquals(Status.NONE, state.status)
        assertEquals(100, volume)
        bench.pass(100)
        assertEquals(4, bench.focus.requests)
    }

    @Test
    fun `nobody asks for the sound any more after a pause`() {
        bench.focus.isGranted = false
        radio.play(ONE)
        radio.toggle()
        assertEquals(Status.PAUSED, state.status)
        bench.pass(60)
        assertEquals(1, bench.focus.requests)
    }

    @Test
    fun `it does not cut off the navigation to get what it has`() {
        bench.hear()
        bench.focus.becomes(Focus.BRIEFLY_QUIET)
        radio.play(DLF)
        assertEquals(1, bench.focus.requests)
        assertEquals(50, volume)
        bench.focus.becomes(Focus.FULL)
        assertEquals(100, volume)
    }

    @Test
    fun `whoever presses play while the radio is silenced wants to hear it`() {
        bench.hear(ONE)
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        assertEquals(Status.MUTED, state.status)
        bench.news()
        radio.play()
        assertEquals(listOf("ask"), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the focus is lost while tuning`() {
        radio.play(ONE)
        bench.focus.becomes(Focus.GONE)
        assertFalse(state.on)
        assertEquals(Status.MUTED, state.status)
        bench.news()
        // The tuner had already begun.
        bench.player.sounds()
        bench.tuner.signal(4)
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.MUTED, state.status)
        assertEquals(0, state.signal)
        assertEquals(0, bench.loop.waiting)
    }

    @Test
    fun `the focus is lost for a moment while tuning`() {
        radio.play(ONE)
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        assertEquals(Status.MUTED, state.status)
        bench.player.sounds()
        bench.focus.becomes(Focus.FULL)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `news about a sound that was given back do not matter`() {
        bench.hear()
        radio.pause()
        bench.news()
        bench.focus.becomes(Focus.GONE)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(emptyList<String>(), bench.news())
        bench.focus.becomes(Focus.FULL)
        assertEquals(Status.PAUSED, state.status)
        assertFalse(state.on)
    }

    @Test
    fun `sound settings act at once`() {
        bench.hear()
        bench.prefs.volume = 30
        assertEquals(30, volume)
        bench.prefs.evenVolume = true
        bench.prefs.lessNoise = true
        assertTrue(bench.player.evenVolume)
        assertTrue(bench.player.lessNoise)
        bench.focus.becomes(Focus.BRIEFLY_QUIET)
        assertEquals(15, volume)
        bench.prefs.volumeForOthers = 10
        assertEquals(3, volume)
        bench.prefs.muteForOthers = true
        assertEquals(0, volume)
        assertEquals(Status.MUTED, state.status)
        bench.prefs.muteForOthers = false
        assertEquals(3, volume)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `sound settings are there from the beginning`() {
        val prefs = Prefs(Prefs.Memory(mapOf("volume" to "40", "evenVolume" to "true")))
        val bench = Bench(prefs)
        assertEquals(40, Math.round(bench.player.volume * 100))
        assertTrue(bench.player.evenVolume)
        assertFalse(bench.player.lessNoise)
    }

    @Test
    fun `the pause ends the silence of another app`() {
        bench.prefs.closeForOthers = false
        bench.hear()
        bench.focus.becomes(Focus.GONE)
        radio.pause()
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertEquals(Status.NONE, state.status)
        assertEquals(100, volume)
    }

    @Test
    fun `whoever gets the sound back in time loses nothing`() {
        bench.prefs.closeForOthers = false
        bench.surf()
        bench.focus.becomes(Focus.GONE)
        bench.pass(50)
        bench.focus.becomes(Focus.FULL)
        bench.pass(100)
        assertFalse(bench.web.hold)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a pause while another app plays still fills the memory`() {
        bench.prefs.closeForOthers = false
        bench.surf()
        bench.focus.becomes(Focus.GONE)
        bench.pass(30)
        radio.pause()
        bench.pass(100)
        assertFalse(bench.web.hold)
        bench.player.isFull = true
        bench.pass(1)
        assertTrue(bench.web.hold)
    }

    @Test
    fun `bars are only drawn for what is heard`() {
        val bars = FloatArray(24)
        assertFalse(radio.spectrum(bars))
        bench.hear()
        assertTrue(radio.spectrum(bars))
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        assertFalse(radio.spectrum(bars))
        bench.focus.becomes(Focus.FULL)
        radio.pause()
        assertFalse(radio.spectrum(bars))
        radio.play(SALAD)
        bench.player.silent = true
        assertFalse(radio.spectrum(bars))
    }
}
