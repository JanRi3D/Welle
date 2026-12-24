package me.ri3d.welle.radio

import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.Usage
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FIP
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state

    private fun goOnline() {
        bench.online.addresses[ONE.id] = "http://one.example/live"
        radio.play(ONE)
        bench.pass(13)
        bench.web.connects()
        bench.player.sounds()
        assertTrue(state.online)
    }

    @Test
    fun `what is loaded is counted, for web radio and for DAB`() {
        bench.surf()
        bench.web.ear!!.loaded(500)
        goOnline()
        bench.web.ear!!.loaded(70)
        bench.web.ear!!.loaded(7)
        assertEquals(Usage(web = 500, dab = 77), bench.meter.month)
    }

    @Test
    fun `the quality the listener wants`() {
        bench.prefs.quality = Quality.BEST
        radio.play(SALAD)
        assertEquals(Quality.BEST, bench.web.quality)
        bench.prefs.quality = Quality.LOW
        bench.web.ear!!.loaded(1)
        assertEquals(Quality.LOW, bench.web.quality)
    }

    @Test
    fun `a full memory stays at rest when the quality changes`() {
        bench.surf()
        radio.pause()
        bench.player.isFull = true
        bench.pass(2)
        assertEquals(true, bench.web.hold)
        bench.prefs.quality = Quality.LOW
        bench.news()
        // The rest of what was on its way.
        bench.web.ear!!.loaded(1)
        assertEquals(emptyList<String>(), bench.news())
        bench.player.isFull = false
        radio.play()
        bench.web.ear!!.loaded(1)
        assertEquals(Quality.LOW, bench.web.quality)
        assertEquals(false, bench.web.hold)
    }

    @Test
    fun `less quality when the data is used up`() {
        bench.prefs.quality = Quality.BEST
        bench.surf()
        bench.news()
        bench.meter.isOver = true
        bench.web.ear!!.loaded(1)
        assertEquals(listOf("web http://ice.example/salad LOW"), bench.news())
        assertEquals(Status.NONE, state.status)
        bench.web.ear!!.loaded(1)
        assertEquals(emptyList<String>(), bench.news())
        // A new month.
        bench.meter.isOver = false
        bench.web.ear!!.loaded(1)
        assertEquals(listOf("web http://ice.example/salad BEST"), bench.news())
    }

    @Test
    fun `the listener does not mind`() {
        bench.prefs.atLimit = AtLimit.GO_ON
        bench.surf()
        bench.news()
        bench.meter.isOver = true
        bench.web.ear!!.loaded(1)
        assertEquals(emptyList<String>(), bench.news())
        assertTrue(state.on)
    }

    @Test
    fun `it stops when the data is used up`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.surf()
        bench.news()
        bench.meter.isOver = true
        bench.web.ear!!.loaded(1)
        assertEquals(listOf("web close", "close", "let go"), bench.news())
        assertEquals(Status.DATA_USED_UP, state.status)
        assertFalse(state.on)
        assertFalse(bench.prefs.paused)

        radio.toggle()
        assertTrue(state.on)
        assertEquals(Status.CONNECTING, state.status)
        bench.web.ear!!.loaded(1_000_000)
        assertTrue(state.on)
        radio.play(FIP)
        bench.web.ear!!.loaded(1_000_000)
        assertTrue(state.on)
        assertEquals("http://fip.example/live", bench.web.url)

        // The next start asks again.
        radio.close()
        radio.start()
        radio.play()
        assertFalse(state.on)
        assertEquals(Status.DATA_USED_UP, state.status)
    }

    @Test
    fun `a DAB station leaves the internet and waits for the antenna`() {
        bench.prefs.atLimit = AtLimit.STOP
        goOnline()
        bench.meter.isOver = true
        bench.web.ear!!.loaded(1)
        assertEquals(Status.NO_SIGNAL_NO_DATA, state.status)
        assertTrue(state.on)
        assertFalse(state.online)
        assertNull(bench.web.url)
        bench.pass(100)
        radio.play()
        bench.pass(100)
        assertEquals(Status.NO_SIGNAL_NO_DATA, state.status)
        assertEquals(1, bench.online.questions.size)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)

        // The listener does not mind any more.
        bench.player.sounds(false)
        bench.pass(100)
        assertEquals(Status.NO_SIGNAL_NO_DATA, state.status)
        bench.prefs.atLimit = AtLimit.LOW
        bench.pass(0)
        assertEquals(Status.GOING_ONLINE, state.status)
        assertEquals(Quality.LOW, bench.web.quality)
    }

    @Test
    fun `a signal in time, and the used-up data does not matter`() {
        bench.prefs.atLimit = AtLimit.STOP
        goOnline()
        bench.player.behind = 60
        bench.meter.isOver = true
        bench.news()
        bench.web.ear!!.loaded(1)
        // What is in the memory can still be heard.
        assertEquals(listOf("web close", "go on 600 ms", "tune radioeins 194064"), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `without data left a DAB station stays with the antenna`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.meter.isOver = true
        bench.online.addresses[ONE.id] = "http://one.example/live"
        radio.play(ONE)
        bench.pass(100)
        assertEquals(Status.NO_SIGNAL_NO_DATA, state.status)
        assertEquals(0, bench.online.questions.size)
        assertTrue(state.on)
    }

    @Test
    fun `without data left a web station has to be asked for twice`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.meter.isOver = true
        radio.play(SALAD)
        assertEquals(Status.DATA_USED_UP, state.status)
        assertEquals(SALAD, state.station)
        assertFalse(state.on)
        assertFalse(bench.news().any { it.startsWith("web") })
        // DAB costs nothing, and playing it is no agreement.
        radio.play(DLF)
        assertTrue(state.on)
        radio.play(SALAD)
        assertEquals(Status.DATA_USED_UP, state.status)
        radio.play(SALAD)
        assertTrue(state.on)
        assertEquals(Status.CONNECTING, state.status)
    }

    @Test
    fun `stepping past web stations is no agreement`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.meter.isOver = true
        bench.library.setPreset(0, SALAD.id)
        bench.library.setPreset(1, FIP.id)
        bench.library.setPreset(2, DLF.id)
        radio.play(SALAD)
        radio.next()
        assertEquals(FIP, state.station)
        assertEquals(Status.DATA_USED_UP, state.status)
        radio.next()
        assertEquals(DLF, state.station)
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `the data is used up during a pause`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.surf()
        radio.pause()
        bench.meter.isOver = true
        bench.web.ear!!.loaded(1)
        assertEquals(Status.DATA_USED_UP, state.status)
        assertTrue(bench.prefs.paused)
        assertEquals(null, bench.web.url)
        radio.play()
        assertEquals(Status.CONNECTING, state.status)
    }

    @Test
    fun `an old connection does not stop the antenna`() {
        bench.prefs.atLimit = AtLimit.STOP
        bench.surf()
        val old = bench.web.ear!!
        radio.play(ONE)
        bench.meter.isOver = true
        old.loaded(1000)
        assertEquals(1000, bench.meter.month.web)
        assertTrue(state.on)
        assertEquals(Status.TUNING, state.status)
    }
}
