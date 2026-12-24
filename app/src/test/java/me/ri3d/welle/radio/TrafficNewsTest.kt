package me.ri3d.welle.radio

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.radio.Bench.Companion.BERLIN
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.INFO
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import me.ri3d.welle.system.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficNewsTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state
    private val home = listOf("end interlude", "tune radioeins 194064")

    /** Radioeins plays, and Inforadio has traffic news. */
    private fun begin() {
        bench.hear(ONE)
        bench.news()
        bench.tuner.news(INFO.sid, true)
        assertEquals(listOf("interlude 600 ms", "tune Inforadio 194064"), bench.news())
    }

    /** Inforadio is through, and what was still in the reserve has been heard, too. */
    private fun end() {
        bench.tuner.news(INFO.sid, false)
        bench.pass(0.6)
    }

    @Test
    fun `there and back`() {
        begin()
        assertEquals(INFO, state.traffic)
        assertEquals(ONE, state.station)
        assertEquals(Status.NONE, state.status)
        bench.player.sounds()
        bench.pass(60)
        assertEquals(INFO, state.traffic)
        end()
        assertEquals(home, bench.news())
        assertNull(state.traffic)
        assertEquals(Status.NONE, state.status)
        bench.player.sounds()
        bench.pass(60)
        assertEquals(Status.NONE, state.status)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `they are heard to the end`() {
        bench.prefs.steady = true
        bench.hear(ONE)
        bench.tuner.news(INFO.sid, true)
        bench.player.sounds()
        bench.pass(30)
        bench.tuner.news(INFO.sid, false)
        // So much is still in the reserve.
        bench.pass(3)
        bench.tuner.news(INFO.sid, false)
        bench.pass(0.9)
        assertEquals(INFO, state.traffic)
        bench.pass(0.1)
        assertNull(state.traffic)
    }

    @Test
    fun `whoever skips the last words hears the next news`() {
        begin()
        bench.player.sounds()
        bench.tuner.news(INFO.sid, false)
        radio.skipTraffic()
        assertNull(state.traffic)
        bench.player.sounds()
        bench.pass(60)
        assertNull(state.traffic)
        bench.tuner.news(INFO.sid, true)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `the station does not come back afterwards`() {
        begin()
        bench.player.sounds()
        end()
        bench.tuner.signal(0)
        bench.pass(1.9)
        assertEquals(Status.NONE, state.status)
        bench.pass(0.1)
        assertEquals(Status.TUNING, state.status)
        bench.pass(3)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `the news stay on the frequency of the station`() {
        bench.library.add(INFO.copy(spots = listOf(Bench.HERE, BERLIN)))
        bench.hear(ONE)
        bench.tuner.news(INFO.sid, true)
        assertEquals(BERLIN, bench.tuner.spot)
        assertEquals(BERLIN, state.spot)
    }

    @Test
    fun `news that cannot be heard`() {
        begin()
        bench.pass(5.9)
        assertEquals(INFO, state.traffic)
        bench.pass(0.1)
        assertNull(state.traffic)
        assertEquals(home, bench.news())
        // They are still on, but that did not work.
        bench.player.sounds()
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        // Nor would it with those of another station right now.
        bench.tuner.news(FRITZ.sid, true)
        assertNull(state.traffic)
        bench.pass(30)
        bench.tuner.news(FRITZ.sid, true)
        assertEquals(FRITZ, state.traffic)
    }

    @Test
    fun `the signal goes during the news`() {
        begin()
        // Some players begin with the silence.
        bench.player.sounds(false)
        bench.pass(4)
        assertEquals(INFO, state.traffic)
        bench.player.sounds()
        bench.pass(30)
        bench.player.sounds(false)
        bench.pass(1)
        bench.player.sounds()
        bench.pass(30)
        assertEquals(INFO, state.traffic)
        bench.player.sounds(false)
        bench.pass(2)
        assertNull(state.traffic)
        assertEquals(home, bench.news())
    }

    @Test
    fun `nobody can decode the news`() {
        begin()
        bench.player.listener!!.undecodable()
        assertNull(state.traffic)
        assertEquals(home, bench.news())
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `news that the listener skips are not followed again`() {
        begin()
        bench.player.sounds()
        radio.skipTraffic()
        assertNull(state.traffic)
        assertEquals(home, bench.news())
        bench.tuner.news(INFO.sid, true)
        bench.pass(1)
        bench.tuner.news(INFO.sid, true)
        assertEquals(emptyList<String>(), bench.news())
        // Others are, and so are the next ones.
        bench.tuner.news(FRITZ.sid, true)
        assertEquals(FRITZ, state.traffic)
        bench.player.sounds()
        bench.tuner.news(FRITZ.sid, false)
        bench.pass(1)
        bench.tuner.news(INFO.sid, false)
        bench.tuner.news(INFO.sid, true)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `skipped news without an end are forgotten some day`() {
        begin()
        radio.skipTraffic()
        bench.player.sounds()
        bench.pass(599)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        bench.pass(1)
        bench.tuner.news(INFO.sid, true)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `news that never end`() {
        begin()
        bench.player.sounds()
        bench.pass(599)
        assertEquals(INFO, state.traffic)
        bench.pass(1)
        assertNull(state.traffic)
        assertEquals(home, bench.news())
    }

    @Test
    fun `they end while the tuner is still switching`() {
        begin()
        bench.tuner.news(INFO.sid, false)
        assertNull(state.traffic)
        assertEquals(home, bench.news())
        // The sound that comes is the one of the station again.
        bench.player.sounds()
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        bench.pass(30)
        assertEquals(Status.NONE, state.status)
        bench.tuner.news(INFO.sid, true)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `only the end of the news that are on counts`() {
        begin()
        bench.player.sounds()
        bench.tuner.news(FRITZ.sid, true)
        bench.tuner.news(FRITZ.sid, false)
        assertEquals(INFO, state.traffic)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `whoever wants none gets none`() {
        bench.prefs.traffic = false
        bench.hear(ONE)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        bench.prefs.traffic = true
        bench.tuner.news(INFO.sid, true)
        assertEquals(INFO, state.traffic)
        bench.prefs.traffic = false
        assertNull(state.traffic)
    }

    @Test
    fun `an unknown station is ignored`() {
        bench.hear(ONE)
        bench.tuner.news(0xBEEF, true)
        assertNull(state.traffic)
    }

    @Test
    fun `the station itself has the news`() {
        bench.hear(ONE)
        bench.news()
        bench.tuner.news(ONE.sid, true)
        assertNull(state.traffic)
        assertEquals(emptyList<String>(), bench.news())
        bench.tuner.news(ONE.sid, false)
        // Someone who is behind would hear them too late.
        bench.player.behind = 200
        bench.tuner.news(ONE.sid, true)
        assertEquals(ONE, state.traffic)
    }

    @Test
    fun `whoever leaves a station during its news is not led back`() {
        bench.hear(ONE)
        bench.tuner.news(ONE.sid, true)
        bench.hear(FRITZ)
        // The tuner tells them again on the new station.
        bench.tuner.news(ONE.sid, true)
        assertNull(state.traffic)
        bench.tuner.news(ONE.sid, false)
        bench.tuner.news(ONE.sid, true)
        assertEquals(ONE, state.traffic)
    }

    @Test
    fun `news that began during those of another station are followed next`() {
        begin()
        bench.player.sounds()
        bench.tuner.news(FRITZ.sid, true)
        bench.pass(30)
        assertEquals(INFO, state.traffic)
        end()
        assertNull(state.traffic)
        bench.player.sounds()
        assertEquals(FRITZ, state.traffic)
        // Skipped ones stay skipped.
        radio.skipTraffic()
        bench.player.sounds()
        assertNull(state.traffic)
    }

    @Test
    fun `news that began on the way over the internet are followed after the return`() {
        bench.online.addresses[ONE.id] = "http://one.example/live"
        bench.hear(ONE)
        bench.player.sounds(false)
        bench.pass(10)
        bench.web.connects()
        bench.player.sounds()
        bench.receive(3)
        bench.tuner.news(INFO.sid, true)
        assertTrue(state.online)
        assertNull(state.traffic)
        bench.receive(9)
        assertFalse(state.online)
        bench.player.sounds()
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `news that began during a phone call are followed when the sound is granted`() {
        bench.focus.isGranted = false
        radio.play(ONE)
        bench.player.sounds()
        bench.tuner.signal(4)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        bench.focus.isGranted = true
        bench.pass(10)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `news that began during a pause are followed afterwards`() {
        bench.hear(ONE)
        radio.pause()
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        radio.play()
        assertEquals(INFO, state.traffic)
        bench.player.sounds()
        end()
        radio.pause()
        bench.tuner.news(INFO.sid, true)
        bench.tuner.news(INFO.sid, false)
        radio.play()
        assertNull(state.traffic)
    }

    @Test
    fun `without a signal the memory is not interrupted for them`() {
        bench.hear(ONE)
        bench.player.behind = 200
        radio.pause()
        bench.tuner.news(INFO.sid, true)
        bench.tuner.signal(0)
        radio.play()
        bench.player.sounds()
        assertNull(state.traffic)
        // The tunnel is over, and they still go on.
        bench.tuner.signal(3)
        assertEquals(INFO, state.traffic)
    }

    @Test
    fun `behind live the memory goes on afterwards`() {
        bench.hear(ONE)
        bench.player.behind = 200
        bench.pass(10)
        bench.tuner.news(INFO.sid, true)
        bench.player.sounds()
        bench.player.behind = 0
        bench.pass(20)
        assertEquals(200, state.behind)
        bench.player.behind = 220
        end()
        assertEquals(220, state.behind)
        bench.player.sounds()
        bench.pass(100)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `no news while another app has the sound`() {
        bench.hear(ONE)
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        // They are still on when the call ends.
        bench.focus.becomes(Focus.FULL)
        assertEquals(INFO, state.traffic)
        // During the news a call only silences them.
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        assertEquals(Status.MUTED, state.status)
        assertEquals(INFO, state.traffic)
        bench.focus.becomes(Focus.FULL)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `another app takes the sound during the news`() {
        begin()
        bench.player.sounds()
        bench.focus.becomes(Focus.GONE)
        assertNull(state.traffic)
        assertFalse(state.on)
        assertEquals(Status.MUTED, state.status)
        assertEquals(listOf("stop", "close", "let go"), bench.news())
    }

    @Test
    fun `no news over the internet or for web radio`() {
        bench.online.addresses[ONE.id] = "http://one.example/live"
        radio.play(ONE)
        bench.pass(13)
        bench.player.sounds()
        assertTrue(state.online)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        radio.play(SALAD)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
    }

    @Test
    fun `another station during the news`() {
        begin()
        bench.player.sounds()
        radio.play(DLF)
        assertNull(state.traffic)
        assertEquals(DLF, state.station)
        assertEquals(listOf("close", "open 600 s 600 ms", "tune Deutschlandfunk 178352"), bench.news())
        assertEquals(Status.TUNING, state.status)
        bench.player.sounds()
        // The end of the old news has no meaning any more.
        bench.tuner.news(INFO.sid, false)
        bench.pass(700)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `the listener chooses the station that has the news`() {
        begin()
        bench.player.sounds()
        radio.play(INFO)
        assertEquals(INFO, state.station)
        assertNull(state.traffic)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
    }

    @Test
    fun `pressing the station again returns to it`() {
        begin()
        radio.play(ONE)
        assertNull(state.traffic)
        assertEquals(home, bench.news())
    }

    @Test
    fun `play leaves the news alone`() {
        begin()
        radio.play()
        assertEquals(INFO, state.traffic)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `a pause during the news`() {
        begin()
        bench.player.sounds()
        radio.pause()
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(home + listOf("pause", "let go"), bench.news())
        assertTrue(bench.player.paused)
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `a scan during the news`() {
        begin()
        radio.startScan()
        assertNull(state.traffic)
        assertEquals(listOf("stop", "close", "let go", "scan 0"), bench.news())
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
    }

    @Test
    fun `the tuner goes away during the news`() {
        begin()
        bench.player.sounds()
        bench.tuner.becomes(TunerState.LOST)
        assertNull(state.traffic)
        assertEquals(listOf("end interlude"), bench.news())
        bench.pass(5)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.tuner.becomes(TunerState.READY)
        assertEquals("tune radioeins 194064", bench.news().last())
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the station leaves the library during the news`() {
        begin()
        bench.player.sounds()
        bench.library.remove(ONE.id)
        assertNull(state.traffic)
        assertFalse(state.on)
        assertEquals(DLF, state.station)
        assertEquals(listOf("stop", "close", "let go"), bench.news())
    }

    @Test
    fun `the search for a lost station rests during the news`() {
        bench.online.addresses[ONE.id] = "http://one.example/live"
        bench.prefs.online = false
        radio.play(ONE)
        bench.pass(20)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.tuner.news(INFO.sid, true)
        bench.player.sounds()
        bench.news()
        bench.prefs.online = true
        bench.pass(60)
        assertEquals(INFO, state.traffic)
        assertEquals(emptyList<String>(), bench.news())
        // It goes on afterwards.
        end()
        bench.pass(13)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    // During a pause

    private fun beginPaused() {
        bench.prefs.trafficWhilePaused = true
        bench.hear(ONE)
        radio.pause()
        bench.news()
        bench.tuner.news(INFO.sid, true)
    }

    @Test
    fun `news end a pause for a while`() {
        beginPaused()
        assertEquals(listOf("ask", "interlude 600 ms", "tune Inforadio 194064"), bench.news())
        assertEquals(INFO, state.traffic)
        assertEquals(Status.NONE, state.status)
        assertFalse(state.on)
        assertTrue(bench.prefs.paused)
        bench.player.sounds()
        assertTrue(radio.spectrum(FloatArray(24)))
        end()
        assertEquals(listOf("end interlude", "pause", "let go", "tune radioeins 194064"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        assertTrue(bench.player.paused)
        bench.pass(300)
        assertEquals(emptyList<String>(), bench.news())
        radio.play()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a pause stays a pause unless the listener wants news`() {
        bench.hear(ONE)
        radio.pause()
        bench.news()
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `news do not disturb another app`() {
        bench.focus.othersPlay = true
        beginPaused()
        assertNull(state.traffic)
        assertEquals(emptyList<String>(), bench.news())
        bench.focus.othersPlay = false
        bench.focus.isGranted = false
        bench.tuner.news(INFO.sid, true)
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(listOf("ask", "let go"), bench.news())
        bench.pass(60)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `another app takes the sound during news in a pause`() {
        beginPaused()
        bench.news()
        bench.focus.becomes(Focus.GONE)
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(listOf("end interlude", "pause", "let go", "tune radioeins 194064"), bench.news())
    }

    @Test
    fun `the main button ends news in a pause`() {
        beginPaused()
        radio.toggle()
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertTrue(bench.player.paused)
        assertFalse(state.on)
    }

    @Test
    fun `a pause during news in a pause`() {
        beginPaused()
        bench.news()
        radio.pause()
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(listOf("end interlude", "pause", "let go", "tune radioeins 194064"), bench.news())
    }

    @Test
    fun `play during news in a pause returns to the station`() {
        beginPaused()
        bench.news()
        radio.play()
        assertNull(state.traffic)
        assertTrue(state.on)
        assertEquals(Status.NONE, state.status)
        assertFalse(bench.player.paused)
        assertEquals(listOf("end interlude", "tune radioeins 194064", "play"), bench.news())
    }

    @Test
    fun `without a memory the tuner still waits for news in a pause`() {
        bench.prefs.goBack = 0
        beginPaused()
        assertEquals(INFO, state.traffic)
        bench.player.sounds()
        end()
        assertEquals(Status.PAUSED, state.status)
        bench.news()
        radio.play()
        assertEquals(listOf("ask", "open 0 s 600 ms", "tune radioeins 194064"), bench.news())
    }

    @Test
    fun `the listener wants no more news in a pause`() {
        beginPaused()
        bench.prefs.trafficWhilePaused = false
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(ONE, bench.tuner.station)
    }

    @Test
    fun `the tuner does not wait for news that nobody wants`() {
        bench.prefs.goBack = 0
        beginPaused()
        bench.news()
        bench.prefs.traffic = false
        assertEquals(listOf("end interlude", "pause", "let go", "tune radioeins 194064", "stop", "close"), bench.news())
        assertNull(state.traffic)
        assertEquals(Status.PAUSED, state.status)
        assertEquals(0, bench.loop.waiting)
    }

    // Texts and pictures

    @Test
    fun `text and picture are those of the news`() {
        val slide = Slide(ByteArray(0), 7)
        bench.hear(ONE)
        bench.player.listener!!.text(RadioText("One"))
        bench.player.listener!!.slide(slide)
        bench.tuner.news(INFO.sid, true)
        assertNull(state.text)
        assertNull(state.slide)
        bench.player.listener!!.text(RadioText("Jam"))
        assertEquals("Jam", state.text?.text)
        bench.tuner.news(INFO.sid, false)
        assertEquals("One", state.text?.text)
        assertEquals(slide, state.slide)
    }
}
