package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FIP
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.INFO
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state

    @Test
    fun `a DAB station is tuned until it sounds`() {
        radio.play(ONE)
        assertEquals(listOf("ask", "open 600 s 600 ms", "tune radioeins 194064"), bench.news())
        assertEquals(Status.TUNING, state.status)
        assertTrue(state.on)
        assertEquals(ONE, state.station)
        assertEquals(ONE.spots[0], state.spot)
        assertEquals(ONE.id, bench.prefs.lastStation)
        assertFalse(bench.prefs.paused)

        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a steadier reception needs a larger reserve`() {
        bench.prefs.steady = true
        bench.prefs.goBack = 5
        radio.play(ONE)
        radio.play(SALAD)
        assertEquals(listOf("open 300 s 4000 ms", "open 300 s 6000 ms"), bench.news().filter { it.startsWith("open") })
    }

    @Test
    fun `it waits for the tuner`() {
        bench.tuner.state = TunerState.NONE
        radio.play(ONE)
        assertEquals(listOf("ask", "open 600 s 600 ms", "search"), bench.news())
        assertEquals(Status.TUNING, state.status)
        assertTrue(state.searched)
        bench.tuner.becomes(TunerState.STARTING)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(3)
        bench.tuner.becomes(TunerState.READY)
        assertEquals(listOf("tune radioeins 194064"), bench.news())
        assertEquals(Status.TUNING, state.status)
        // The time for the first sound begins with the tuning.
        bench.pass(4)
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `a tuner that is ready at once is tuned once`() {
        bench.tuner.state = TunerState.NONE
        bench.tuner.found = TunerState.READY
        radio.play(ONE)
        assertEquals(1, bench.news().count { it.startsWith("tune") })
    }

    @Test
    fun `nothing is tuned when the listener paused before the tuner was ready`() {
        bench.tuner.state = TunerState.STARTING
        radio.play(ONE)
        radio.pause()
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        assertEquals(emptyList<String>(), bench.news())
        radio.play()
        assertEquals(listOf("ask", "tune radioeins 194064", "play"), bench.news())
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `the frequency that worked last comes first`() {
        radio.play(FRITZ)
        assertEquals(194064, bench.tuner.spot?.khz)
        bench.pass(5)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertEquals(211648, bench.tuner.spot?.khz)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        radio.play(DLF)
        radio.play(FRITZ)
        assertEquals(211648, bench.tuner.spot?.khz)
        assertEquals(211648, state.spot?.khz)
    }

    @Test
    fun `a web station connects, fills up and sounds`() {
        radio.play(SALAD)
        assertEquals(listOf("ask", "open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(Status.CONNECTING, state.status)
        assertNull(state.spot)
        assertEquals("", state.stream)
        bench.web.connects("AAC", 64)
        assertEquals(Status.BUFFERING, state.status)
        assertEquals(0, state.percent)
        assertEquals("AAC 64 kbps", state.stream)
        bench.player.listener!!.filling(40)
        assertEquals(Status.BUFFERING, state.status)
        assertEquals(40, state.percent)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        assertEquals(0, state.percent)
    }

    @Test
    fun `a broken connection only matters when the sound runs dry`() {
        bench.surf()
        bench.web.ear!!.lost()
        assertEquals(Status.NONE, state.status)
        bench.player.sounds(false)
        assertEquals(Status.RECONNECTING, state.status)
        bench.web.connects()
        assertEquals(Status.BUFFERING, state.status)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a slow connection fills up again`() {
        bench.surf()
        bench.player.sounds(false)
        assertEquals(Status.BUFFERING, state.status)
        assertEquals(0, state.percent)
        bench.player.listener!!.filling(70)
        assertEquals(70, state.percent)
    }

    @Test
    fun `a web station that does not answer is tried again every minute`() {
        radio.play(SALAD)
        bench.web.ear!!.failed()
        assertEquals(Status.NO_ANSWER, state.status)
        bench.news()
        bench.pass(59)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(1)
        assertEquals(listOf("web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(Status.NO_ANSWER, state.status)
        bench.web.ear!!.failed()
        bench.pass(60)
        bench.web.connects()
        assertEquals(Status.BUFFERING, state.status)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a web station is tried again as soon as there is a network`() {
        radio.play(SALAD)
        radio.networkCame()
        assertEquals("it is being tried already", 1, bench.news().count { it.startsWith("web http") })
        bench.web.ear!!.failed()
        bench.news()
        radio.networkCame()
        assertEquals(listOf("web http://ice.example/salad MEDIUM"), bench.news())
        bench.web.connects()
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        bench.pass(120)
        assertEquals("the try after a minute is off", 0, bench.news().count { it.startsWith("web http") })
    }

    @Test
    fun `a network changes nothing for a listener who paused`() {
        radio.play(SALAD)
        bench.web.ear!!.failed()
        radio.pause()
        bench.news()
        radio.networkCame()
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `the listener need not wait for the next try`() {
        radio.play(SALAD)
        bench.web.ear!!.failed()
        bench.news()
        radio.play(SALAD)
        assertEquals(listOf("web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(Status.CONNECTING, state.status)
    }

    @Test
    fun `a connection that hangs is made anew`() {
        radio.play(SALAD)
        bench.web.connects()
        bench.pass(50)
        bench.player.listener!!.filling(1)
        bench.news()
        bench.pass(59)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(1)
        assertEquals(listOf("web http://ice.example/salad MEDIUM"), bench.news())
    }

    @Test
    fun `a connection that is being restored gets the time of a long tunnel`() {
        bench.surf()
        bench.web.ear!!.lost()
        bench.player.sounds(false)
        bench.news()
        bench.pass(290)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.RECONNECTING, state.status)
        bench.pass(10)
        assertEquals(listOf("web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(Status.RECONNECTING, state.status)
    }

    @Test
    fun `a web station nobody can decode`() {
        radio.play(SALAD)
        bench.web.connects()
        bench.news()
        bench.player.listener!!.undecodable()
        assertEquals(Status.UNPLAYABLE, state.status)
        assertEquals(listOf("web close"), bench.news())
        // The player gave up on that programme, so it gets a new one.
        bench.pass(60)
        assertEquals(listOf("open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(Status.UNPLAYABLE, state.status)
        radio.play()
        assertEquals(Status.CONNECTING, state.status)
        bench.web.ear!!.failed()
        assertEquals(Status.NO_ANSWER, state.status)
    }

    @Test
    fun `a DAB station nobody can decode`() {
        radio.play(FRITZ)
        bench.player.listener!!.undecodable()
        assertEquals(Status.UNPLAYABLE, state.status)
        bench.news()
        // Maybe the device was only busy. Another frequency has the same sound.
        val again = listOf("open 600 s 600 ms", "tune Fritz 194064")
        bench.pass(4.9)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(0.1)
        assertEquals(again, bench.news())
        assertEquals(Status.UNPLAYABLE, state.status)
        repeat(3) {
            bench.player.listener!!.undecodable()
            bench.pass(59.9)
            assertEquals(emptyList<String>(), bench.news())
            bench.pass(0.1)
            assertEquals(again, bench.news())
            assertEquals(Status.UNPLAYABLE, state.status)
        }
        radio.play()
        assertEquals(again, bench.news())
        assertEquals(Status.TUNING, state.status)
        bench.player.listener!!.undecodable()
        bench.pass(5)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        bench.news()
        bench.pass(200)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `the adapter comes back while nobody can decode the station`() {
        radio.play(FRITZ)
        bench.player.listener!!.undecodable()
        bench.tuner.becomes(TunerState.LOST)
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        // The player gave up on the old programme.
        assertEquals(listOf("open 600 s 600 ms", "tune Fritz 194064"), bench.news())
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `the station that plays only goes on playing`() {
        bench.hear()
        bench.news()
        radio.play(ONE)
        radio.play()
        assertEquals(emptyList<String>(), bench.news())
        bench.player.behind = 60
        radio.play(ONE)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(60, bench.player.behind)
    }

    @Test
    fun `from the antenna to the internet and back`() {
        bench.hear(ONE)
        bench.news()
        radio.play(SALAD)
        assertEquals(listOf("stop", "open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertEquals(0, state.signal)
        radio.play(DLF)
        assertEquals(listOf("web close", "open 600 s 600 ms", "tune Deutschlandfunk 178352"), bench.news())
        // From one DAB station to the next the tuner is not stopped, so that it stays in step with the ensemble.
        radio.play(ONE)
        assertEquals(listOf("open 600 s 600 ms", "tune radioeins 194064"), bench.news())
    }

    @Test
    fun `the signal is that of the tuned frequency`() {
        bench.hear(ONE)
        radio.play(INFO)
        assertEquals(4, state.signal)
        radio.play(DLF)
        assertEquals(0, state.signal)
        bench.tuner.signal(3)
        assertEquals(3, state.signal)
        radio.play(SALAD)
        assertEquals(0, state.signal)
        // The tuner may not have heard yet that nobody listens any more.
        bench.tuner.signal(3)
        assertEquals(0, state.signal)
    }

    @Test
    fun `what an old station still says is not heard`() {
        radio.play(SALAD)
        val old = bench.web.ear!!
        radio.play(FIP)
        bench.web.connects("AAC", 192)
        bench.news()
        old.connected(StreamInfo("MP3", 64))
        old.lost()
        old.failed()
        assertEquals(Status.BUFFERING, state.status)
        assertEquals("AAC 192 kbps", state.stream)
        assertEquals(emptyList<String>(), bench.news())
        old.loaded(1000)
        assertEquals(1000, bench.meter.month.web)
    }

    @Test
    fun `a station that is not in the list cannot be played`() {
        bench.hear(ONE)
        val before = state
        radio.play(Bench.dab("Nobody", 0x1, Bench.HERE))
        assertEquals(before, state)
    }

    @Test
    fun `the station in the list counts, not the one that was passed`() {
        radio.play(ONE.copy(name = "Old", spots = emptyList()))
        assertEquals(ONE, state.station)
        assertEquals(194064, bench.tuner.spot?.khz)
    }

    @Test
    fun `a station without any frequency has no signal`() {
        val lost = Bench.dab("Lost", 0x2)
        bench.library.add(lost)
        bench.hear(ONE)
        bench.news()
        radio.play(lost)
        assertFalse(bench.news().any { it.startsWith("tune") })
        assertNull(state.spot)
        bench.pass(5)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `the length of the memory counts at once, a larger reserve at the next opening`() {
        bench.hear(ONE)
        bench.news()
        bench.prefs.goBack = 5
        bench.prefs.steady = true
        assertEquals(listOf("keep 300 s"), bench.news())
        radio.play(DLF)
        assertEquals("open 300 s 4000 ms", bench.news().first { it.startsWith("open") })
    }

    @Test
    fun `it begins as it was left`() {
        val prefs = Prefs(Prefs.Memory(mapOf("lastStation" to DLF.id, "paused" to "true")))
        val bench = Bench(prefs)
        assertEquals(DLF, bench.state.station)
        assertEquals(Status.PAUSED, bench.state.status)
        assertFalse(bench.state.on)
        bench.engine.play()
        assertEquals("tune Deutschlandfunk 178352", bench.news().last())
        assertFalse(prefs.paused)
    }
}
