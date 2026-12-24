package me.ri3d.welle.dab

import me.ri3d.welle.dab.TunerState.ASKING
import me.ri3d.welle.dab.TunerState.DENIED
import me.ri3d.welle.dab.TunerState.LOST
import me.ri3d.welle.dab.TunerState.NONE
import me.ri3d.welle.dab.TunerState.READY
import me.ri3d.welle.dab.TunerState.STARTING
import me.ri3d.welle.dab.TunerState.UNSUPPORTED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbTunerTest {
    private val loop = HandLoop()
    private val port = FakePort(loop)
    private val told = FakeListener()
    private val tuner = UsbTuner(port, loop).apply { listener = told }
    private val sink = FakeSink()
    private val one = station("One", 1)
    private val two = station("Two", 2)

    private val events get() = port.adapters.last().events
    private val playing get() = checkNotNull(port.adapters.last().playing)
    private val states get() = told.log.filter { line -> TunerState.entries.any { it.name == line } }.also { told.log.clear() }.joinToString(" ")

    private fun connect(name: String = "usb1") {
        port.plug(name, isAllowed = true)
        tuner.search()
        events.ready()
    }

    @Test
    fun `an adapter with permission starts without a question`() {
        connect()
        assertEquals("STARTING READY", states)
        assertTrue(port.asked.isEmpty())
        tuner.search()
        loop.pass(60_000)
        assertEquals(1, port.adapters.size)
        assertEquals("", states)
    }

    @Test
    fun `an adapter that is plugged in later is found without any word from Android`() {
        tuner.search()
        assertEquals(NONE, tuner.state)
        loop.pass(60_000)
        port.plug("usb1")
        loop.pass(4000)
        assertEquals(ASKING, tuner.state)
        port.answer("usb1", true)
        events.ready()
        assertEquals("ASKING STARTING READY", states)
        assertEquals(listOf("usb1"), port.asked)
    }

    @Test
    fun `nobody looks for the adapter before the first search`() {
        port.plug("usb1", isAllowed = true)
        port.listener?.plugged()
        loop.pass(60_000)
        assertEquals(NONE, tuner.state)
        assertTrue(loop.isIdle)
    }

    @Test
    fun `after a no only a search asks again`() {
        port.plug("usb1")
        tuner.search()
        port.answer("usb1", false)
        assertEquals(DENIED, tuner.state)
        port.listener?.plugged()
        loop.pass(600_000)
        assertEquals(1, port.asked.size)
        tuner.search()
        assertEquals(ASKING, tuner.state)
        assertEquals(2, port.asked.size)
        assertEquals("ASKING DENIED ASKING", states)
    }

    @Test
    fun `a denied adapter that is unplugged and comes back waits for a search`() {
        port.plug("usb1")
        tuner.search()
        port.answer("usb1", false)
        port.unplug("usb1")
        assertEquals(NONE, tuner.state)
        port.plug("usb2")
        port.listener?.plugged()
        loop.pass(60_000)
        assertEquals("ASKING DENIED NONE", states)
        tuner.search()
        assertEquals(listOf("usb1", "usb2"), port.asked)
    }

    @Test
    fun `a yes counts even if Android has said no before, as it does when the question is drawn again`() {
        port.plug("usb1")
        tuner.search()
        port.answer("usb1", false)
        port.answer("usb1", true)
        assertEquals("ASKING DENIED STARTING", states)
    }

    @Test
    fun `an adapter that comes and goes while Android asks is asked about anew`() {
        port.plug("usb1")
        tuner.search()
        port.unplug("usb1")
        assertEquals(NONE, tuner.state)
        port.plug("usb2")
        loop.pass(4000)
        port.answer("usb1", false)
        assertEquals("ASKING NONE ASKING", states)
        assertEquals(listOf("usb1", "usb2"), port.asked)
    }

    @Test
    fun `the no that comes from unplugging is none`() {
        port.plug("usb1")
        tuner.search()
        port.plugged.clear()
        port.answer("usb1", false)
        port.listener?.unplugged("usb1")
        port.plug("usb1")
        loop.pass(4000)
        assertEquals("ASKING NONE ASKING", states)
    }

    @Test
    fun `a question that is still open is not asked twice, a lost one is`() {
        port.plug("usb1")
        tuner.search()
        tuner.search()
        loop.pass(30_000)
        tuner.search()
        assertEquals(1, port.asked.size)
        loop.pass(31_000)
        tuner.search()
        assertEquals(2, port.asked.size)
    }

    @Test
    fun `something else with the same number is left alone`() {
        port.plug("usb1", isAdapter = false, isAllowed = true)
        tuner.search()
        loop.pass(60_000)
        assertEquals("UNSUPPORTED", states)
        assertTrue(port.adapters.isEmpty())
        port.plug("usb2", isAllowed = true)
        loop.pass(4000)
        assertEquals("STARTING", states)
        assertEquals(1, port.adapters.size)
    }

    @Test
    fun `an adapter that does not answer gets three goes, then it is quietly tried again from time to time`() {
        port.plug("usb1", isAllowed = true)
        tuner.search()
        repeat(3) {
            assertEquals(STARTING, tuner.state)
            events.failed()
            loop.pass(2000)
        }
        assertEquals("STARTING UNSUPPORTED", states)
        assertEquals(3, port.adapters.size)
        repeat(10) {
            loop.pass(40_000)
            events.failed()
        }
        assertEquals(13, port.adapters.size)
        assertEquals("", states)
        loop.pass(40_000)
        events.ready()
        assertEquals("READY", states)
    }

    @Test
    fun `an adapter that never says anything counts as one that does not answer`() {
        port.plug("usb1", isAllowed = true)
        tuner.search()
        loop.pass(80_000)
        assertEquals("STARTING UNSUPPORTED", states)
        assertEquals(listOf("20000 close", "20000 close", "20000 close"), port.log)
        port.unplug("usb1")
        assertEquals(NONE, tuner.state)
        connect("usb2")
        assertEquals("NONE STARTING READY", states)
    }

    @Test
    fun `one that has just been plugged in does not wait because another has failed`() {
        port.plug("usb1", isAllowed = true)
        tuner.search()
        repeat(3) {
            events.failed()
            loop.pass(2000)
        }
        port.plugged.remove("usb1")
        port.plug("usb2", isAllowed = true)
        port.listener?.plugged()
        events.ready()
        assertEquals("STARTING UNSUPPORTED STARTING READY", states)
    }

    @Test
    fun `an adapter starts afresh when the device has slept, as it may have been without power`() {
        connect()
        tuner.tune(one, nine, sink)
        loop.pass(6000)
        loop.sleep(3_600_000)
        assertEquals(1, port.adapters.size)
        loop.pass(4000)
        assertEquals(2, port.adapters.size)
        events.ready()
        assertTrue(port.log.last().endsWith("play One 178352"))
        assertEquals("STARTING READY", states)
        loop.pass(8000)
        assertEquals(2, port.adapters.size)
    }

    @Test
    fun `nothing is wanted of an adapter that is not ready, even if the listener searches while another one gets ready`() {
        port.plug("usb1", isAllowed = true)
        tuner.tune(one, nine, sink)
        tuner.search()
        loop.pass(2000)
        loop.sleep(3_600_000)
        told.onState = { if (it == READY) tuner.search() }
        events.ready()
        assertEquals(2, port.adapters.size)
        assertEquals(1, port.log.size)
        events.ready()
        assertEquals("0 play One 178352", port.log.last())
        assertEquals("STARTING READY", states)
        repeat(10) {
            playing.format(63, 2, 48000, false, false)
            playing.frame(byteArrayOf(1))
            loop.pass(3000)
        }
        assertEquals(2, port.adapters.size)
    }

    @Test
    fun `a station waits for the adapter and goes on after it was lost`() {
        tuner.tune(one, nine, sink)
        connect()
        assertEquals("0 play One 178352", port.log.last())
        val programme = playing
        port.unplug("usb1")
        assertEquals("STARTING READY LOST", states)
        assertEquals("0 close", port.log.last())
        loop.pass(60_000)
        port.plug("usb7", isAllowed = true)
        loop.pass(4000)
        events.ready()
        assertEquals("STARTING READY", states)
        assertEquals("0 play One 178352", port.log.last())
        programme.format(63, 2, 48000, true, false)
        assertEquals(listOf("AAC_960 48000"), sink.log)
    }

    @Test
    fun `it notices an unplugged adapter even if Android does not tell`() {
        connect()
        port.plugged.clear()
        port.plug("usb2", isAllowed = true)
        loop.pass(4000)
        assertEquals("STARTING READY LOST STARTING", states)
    }

    @Test
    fun `release lets go of everything`() {
        connect()
        tuner.tune(one, nine, sink)
        val programme = playing
        tuner.release()
        assertEquals("0 close", port.log.last())
        assertEquals("STARTING READY NONE", states)
        programme.format(63, 2, 48000, false, false)
        assertTrue(sink.log.isEmpty())
        loop.pass(60_000)
        port.listener?.plugged()
        assertTrue(loop.isIdle)
        assertEquals(1, port.adapters.size)
        tuner.search()
        events.ready()
        assertEquals("0 close", port.log.last())
        assertEquals("STARTING READY", states)
    }

    @Test
    fun `release takes back the question, too`() {
        port.plug("usb1")
        tuner.search()
        tuner.release()
        port.answer("usb1", true)
        assertEquals("ASKING NONE", states)
        assertTrue(port.adapters.isEmpty())
    }

    @Test
    fun `a listener that releases at once is obeyed`() {
        told.onState = { if (it == READY || it == LOST) tuner.release() }
        tuner.tune(one, nine, sink)
        connect()
        assertEquals("STARTING READY NONE", states)
        assertEquals(listOf("0 close"), port.log)
        told.onState = { if (it == LOST) tuner.release() }
        tuner.search()
        events.ready()
        port.unplug("usb1")
        assertEquals("STARTING READY LOST NONE", states)
        assertTrue(loop.isIdle)
    }

    @Test
    fun `nothing reaches the sink after stop, tune or scan`() {
        connect()
        for (leave in listOf({ tuner.stop() }, { tuner.tune(two, nine, FakeSink()) }, { tuner.scan(0) })) {
            val sink = FakeSink()
            tuner.tune(one, nine, sink)
            loop.pass(5000)
            events.ready()
            loop.pass(5000)
            val programme = playing
            programme.format(63, 2, 48000, false, false)
            programme.frame(ByteArray(1))
            assertEquals(2, sink.log.size)
            leave()
            programme.frame(ByteArray(1))
            programme.format(0, 2, 48000, false, false)
            assertEquals(2, sink.log.size)
        }
    }

    @Test
    fun `a scan tells its way and what it finds`() {
        connect()
        told.log.clear()
        tuner.scan(-3)
        events.scanning(0)
        events.found(one)
        events.scanning(1)
        events.scanning(40)
        events.scanning(41)
        events.ready()
        events.found(two)
        assertEquals(listOf("scanning 0", "found One", "scanning 1", "scanning 40", "scanDone"), told.log)
    }

    @Test
    fun `a stopped scan is silent, and what was wished meanwhile follows`() {
        connect()
        told.log.clear()
        tuner.scan(39)
        events.scanning(39)
        tuner.stopScan()
        tuner.tune(one, nine, sink)
        events.found(one)
        events.scanning(40)
        events.scanning(41)
        events.ready()
        assertEquals(listOf("scanning 39"), told.log)
        assertEquals(listOf("0 scan 39", "0 stopScan", "0 play One 178352"), port.log)
    }

    @Test
    fun `a scan goes on where a lost adapter was`() {
        connect()
        tuner.scan(0)
        events.scanning(0)
        events.scanning(1)
        port.unplug("usb1")
        connect("usb2")
        assertEquals("0 scan 1", port.log.last())
    }

    @Test
    fun `the station that is wished when a scan is done plays when the adapter is through with it`() {
        connect()
        told.onScanDone = { tuner.tune(one, nine, sink) }
        tuner.scan(40)
        events.scanning(40)
        events.scanning(41)
        assertEquals("0 scan 40", port.log.last())
        events.ready()
        assertEquals("0 play One 178352", port.log.last())
    }

    @Test
    fun `traffic news start and end once, also when their station is tuned`() {
        connect()
        tuner.tune(one, nine, sink)
        events.started(playing)
        told.log.clear()
        events.trafficNews(2, true)
        events.trafficNews(2, true)
        tuner.tune(two, nine, sink)
        loop.pass(1000)
        events.started(playing)
        assertEquals(setOf(2), tuner.newsOn)
        events.trafficNews(2, false)
        events.trafficNews(2, false)
        assertEquals(listOf("news 2 true", "news 2 false"), told.log)
        assertEquals(emptySet<Int>(), tuner.newsOn)
    }

    @Test
    fun `traffic news of the channel before are none`() {
        connect()
        tuner.tune(one, nine, sink)
        events.started(playing)
        told.log.clear()
        tuner.tune(two, ten, sink)
        events.trafficNews(3, true)
        loop.pass(1000)
        events.trafficNews(3, true)
        events.started(playing)
        events.trafficNews(3, false)
        events.trafficNews(4, true)
        assertEquals(listOf("news 4 true"), told.log)
    }

    @Test
    fun `traffic news end with the adapter`() {
        connect()
        tuner.tune(one, nine, sink)
        events.started(playing)
        events.trafficNews(2, true)
        told.onNews = { _, on -> if (!on) tuner.tune(two, nine, sink) }
        told.log.clear()
        port.unplug("usb1")
        assertEquals(listOf("news 2 false", "LOST"), told.log)
        connect("usb2")
        assertEquals("0 play Two 178352", port.log.last())
    }

    @Test
    fun `reception is told only while a station is wished`() {
        connect()
        told.log.clear()
        events.signal(3)
        tuner.tune(one, nine, sink)
        events.signal(3)
        tuner.stop()
        events.signal(3)
        assertEquals(listOf("signal 3"), told.log)
    }

    @Test
    fun `a silent adapter starts afresh without the listener noticing`() {
        connect()
        tuner.tune(one, nine, sink)
        events.started(playing)
        events.trafficNews(2, true)
        told.log.clear()
        loop.pass(18_000)
        assertEquals(2, port.adapters.size)
        events.ready()
        assertEquals(listOf("news 2 false"), told.log)
        assertEquals(READY, tuner.state)
        assertTrue(port.log.last().endsWith("play One 178352"))
    }
}
