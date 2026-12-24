package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoticeTest {
    private val dab = Station("dab:1", "Fritz", Source.DAB)
    private val web = Station.web("Paradise", "http://a.example")

    private fun notice(tuner: TunerState, station: Station? = dab, wantsWeb: Boolean = false, hasWeb: Boolean = false, searched: Boolean = true, online: Boolean = false) =
        Notice.of(RadioState(station = station, tuner = tuner, searched = searched, online = online), hasStations = station != null, hasWeb = hasWeb, wantsWeb = wantsWeb)

    @Test
    fun `no message while there is something to hear`() {
        assertNull(notice(TunerState.READY))
        for (state in TunerState.entries) {
            assertNull(notice(state, station = web, hasWeb = true))
            assertNull(notice(state, online = true))
        }
    }

    @Test
    fun `what was kept can still be heard without the adapter`() {
        fun notice(state: RadioState) = Notice.of(state.copy(station = dab, searched = true), hasStations = true, hasWeb = false, wantsWeb = false)
        val behind = RadioState(tuner = TunerState.LOST, on = true, behind = 90, kept = 300)
        assertNull(notice(behind))
        assertNull(notice(behind.copy(tuner = TunerState.STARTING)))
        assertNull(notice(behind.copy(status = Status.MUTED)))
        // Now it has run out.
        assertEquals(Notice.UNPLUGGED, notice(behind.copy(behind = 0)))

        val paused = RadioState(tuner = TunerState.LOST, status = Status.PAUSED, behind = 90, kept = 300)
        assertNull(notice(paused))
        assertEquals(Notice.UNPLUGGED, notice(paused.copy(behind = 0, kept = 0)))
    }

    @Test
    fun `no message while the internet is asked`() {
        for (tuner in TunerState.entries) {
            val state = RadioState(station = dab, on = true, status = Status.GOING_ONLINE, tuner = tuner, searched = true)
            assertNull(Notice.of(state, hasStations = true, hasWeb = false, wantsWeb = false))
        }
    }

    @Test
    fun `every trouble with the adapter has its message`() {
        assertEquals(Notice.NO_ADAPTER, notice(TunerState.NONE))
        assertEquals(Notice.SEARCH_OFF, notice(TunerState.NONE, searched = false))
        assertEquals(Notice.ALLOW_USB, notice(TunerState.ASKING))
        assertEquals(Notice.USB_DENIED, notice(TunerState.DENIED))
        assertEquals(Notice.UNSUPPORTED, notice(TunerState.UNSUPPORTED))
        assertEquals(Notice.STARTING, notice(TunerState.STARTING))
        assertEquals(Notice.UNPLUGGED, notice(TunerState.LOST))
        assertEquals(Notice.NO_STATIONS, notice(TunerState.READY, station = null))
    }

    @Test
    fun `who wants web radio is told how to get some`() {
        assertEquals(Notice.NO_WEB, notice(TunerState.NONE, wantsWeb = true))
        assertEquals(Notice.NO_ADAPTER, notice(TunerState.NONE, wantsWeb = true, hasWeb = true))
    }
}
