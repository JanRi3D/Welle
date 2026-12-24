package me.ri3d.welle.screen

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.Notice
import me.ri3d.welle.radio.Radio
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class ScanStepTest {
    private fun station(name: String, vararg channels: String) =
        Station("dab:$name", name, Source.DAB, spots = channels.map { channel -> Spot(Band.channels.first { it.first == channel }.second, 1, "") })

    @Test
    fun `a scan that is done found something or nothing`() {
        assertEquals(ScanStep.READY, ScanStep.of(ScanState()))
        assertEquals(ScanStep.RUNNING, ScanStep.of(ScanState(ScanPhase.RUNNING)))
        assertEquals(ScanStep.PAUSED, ScanStep.of(ScanState(ScanPhase.PAUSED)))
        assertEquals(ScanStep.NOTHING, ScanStep.of(ScanState(ScanPhase.DONE)))
        assertEquals(ScanStep.FOUND, ScanStep.of(ScanState(ScanPhase.DONE, found = listOf(station("Fritz", "7D")))))
    }

    @Test
    fun `the dial fills up to the channel the scan has reached`() {
        assertEquals(0, ScanState(ScanPhase.RUNNING, index = 0).placesDone)
        for ((index, channel) in Band.channels.withIndex()) {
            val place = Band.dial.indexOf(channel)
            if (place >= 0) assertEquals(channel.first, place, ScanState(ScanPhase.PAUSED, index = index).placesDone)
        }
        assertEquals(Band.dial.size, ScanState(ScanPhase.DONE).placesDone)
    }

    @Test
    fun `every frequency has one mark, that of an N channel beside it`() {
        val found = listOf(station("Fritz", "5A", "13F"), station("radio3", "13F"), station("Sveriges Radio", "10N"))
        assertEquals(setOf(0, Band.dial.indexOfFirst { it.first == "10A" }, 37), ScanState(found = found).places)
        assertEquals(emptySet<Int>(), ScanState().places)
    }

    @Test
    fun `without the adapter the scan has the message of the radio`() {
        val notices = mapOf(
            TunerState.NONE to Notice.NO_ADAPTER,
            TunerState.ASKING to Notice.ALLOW_USB,
            TunerState.DENIED to Notice.USB_DENIED,
            TunerState.UNSUPPORTED to Notice.UNSUPPORTED,
            TunerState.STARTING to Notice.STARTING,
            TunerState.READY to null,
            TunerState.LOST to Notice.UNPLUGGED,
        )
        for (tuner in TunerState.entries) assertEquals(tuner.name, notices.getValue(tuner), RadioState(tuner = tuner, searched = true).adapterNotice())
        assertEquals(Notice.SEARCH_OFF, RadioState(tuner = TunerState.NONE, searched = false).adapterNotice())
    }

    @Test
    fun `web radio is no help for a scan`() {
        val web = Station.web("Paradise", "http://a.example")
        assertEquals(Notice.UNPLUGGED, RadioState(station = web, on = true, tuner = TunerState.LOST).adapterNotice())
        assertEquals(Notice.NO_ADAPTER, RadioState(station = station("Fritz", "7D"), online = true, tuner = TunerState.NONE, searched = true).adapterNotice())
        assertNull(RadioState(station = web, on = true, tuner = TunerState.READY).adapterNotice())
    }

    @Test
    fun `who leaves pauses a running scan and ends one that is done`() {
        assertEquals(emptyList<String>(), callsWhenLeaving(ScanPhase.READY))
        assertEquals(listOf("pauseScan"), callsWhenLeaving(ScanPhase.RUNNING))
        assertEquals(emptyList<String>(), callsWhenLeaving(ScanPhase.PAUSED))
        assertEquals(listOf("discardScan"), callsWhenLeaving(ScanPhase.DONE))
    }

    private fun callsWhenLeaving(phase: ScanPhase): List<String> {
        val calls = ArrayList<String>()
        val radio = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Radio::class.java)) { _, method, _ ->
            if (method.name == "getState") RadioState(scan = ScanState(phase)) else null.also { calls += method.name }
        } as Radio
        radio.leaveScan()
        return calls
    }
}
