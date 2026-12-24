package me.ri3d.welle.system

import me.ri3d.welle.R
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState
import me.ri3d.welle.radio.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardStateTest {
    private val a = dab(1, "Antenne")
    private val b = dab(2, "Bayern 1")
    private val c = dab(3, "Charivari", missing = true)
    private val d = dab(4, "Deutschlandfunk")
    private val web = Station.web("FM4", "http://fm4")
    private val library = Library(null).apply { for (station in listOf(d, web, c, b, a)) add(station) }
    private val plays = RadioState(station = b, on = true, tuner = TunerState.READY, text = RadioText("Good morning"))

    private fun told(state: RadioState, stepAll: Boolean = false) = DashboardState.of(state, library, stepAll, "", "", 7)

    @Test
    fun `a DAB station that plays`() {
        assertEquals(
            DashboardState("dab", "Bayern 1", "Good morning", "", true, "playing", index = 2, count = 3, preset = 0, art = "", artVersion = 7),
            told(plays),
        )
    }

    @Test
    fun `nothing there yet`() {
        val now = DashboardState.of(RadioState(), Library(null), false, "", "", 7)
        assertEquals(DashboardState("dab", "", "", "", false, "idle", 0, 0, 0, "", 7), now)
    }

    @Test
    fun `steps go through the presets as soon as there are two`() {
        library.setPreset(5, d.id)
        assertEquals("a single one is no row", 3, told(plays).count)
        library.setPreset(2, web.id)
        assertEquals("not a preset itself", listOf(0, 2, 0), told(plays).run { listOf(index, count, preset) })
        assertEquals(listOf(2, 2, 6), told(plays.copy(station = d)).run { listOf(index, count, preset) })
        assertEquals("web", told(plays.copy(station = web)).source)
        assertEquals("through all, if the listener wants", listOf(3, 3, 6), told(plays.copy(station = d), stepAll = true).run { listOf(index, count, preset) })
    }

    @Test
    fun `a missing station is only counted while it is chosen`() {
        assertEquals(listOf("Antenne", "Bayern 1", "Deutschlandfunk"), DashboardState.row(library, a, true).map { it.name })
        assertEquals(4, DashboardState.row(library, c, true).size)
        assertEquals(listOf(web), DashboardState.row(library, web, true))
    }

    @Test
    fun `the state in one word`() {
        fun word(state: RadioState) = told(state).state
        for (status in listOf(Status.TUNING, Status.GOING_ONLINE, Status.CONNECTING, Status.BUFFERING, Status.RECONNECTING)) {
            assertEquals("loading", word(plays.copy(status = status)))
        }
        assertEquals("error", word(plays.copy(status = Status.NO_SIGNAL)))
        assertEquals("error", word(plays.copy(status = Status.NO_SIGNAL_NO_DATA)))
        assertEquals("error", word(plays.copy(status = Status.UNPLAYABLE)))
        assertEquals("error", word(plays.copy(status = Status.DATA_USED_UP, on = false)))
        assertEquals("error", word(plays.copy(status = Status.TUNING, tuner = TunerState.LOST)))
        assertEquals("loading", word(plays.copy(status = Status.TUNING, tuner = TunerState.STARTING)))
        assertEquals("idle", word(plays.copy(status = Status.PAUSED, on = false)))
        assertEquals("closed for another app", "idle", word(plays.copy(status = Status.MUTED, on = false)))
        assertEquals("playing", word(plays.copy(status = Status.MUTED)))
        assertEquals("playing", word(plays.copy(on = false, traffic = a)))
        assertEquals("traffic news can be paused, too", true, told(plays.copy(on = false, traffic = a)).playing)
        assertEquals("loading", word(plays.copy(on = false, scan = ScanState(ScanPhase.RUNNING))))
    }

    @Test
    fun `the reason why it is silent`() {
        fun words(state: RadioState) = state.words()
        assertNull(words(plays))
        assertNull(words(RadioState(station = b)))
        assertEquals(Words(R.string.system_no_stations), words(RadioState(status = Status.PAUSED)))
        assertEquals(Words(R.string.system_paused), words(plays.copy(on = false, status = Status.PAUSED)))
        assertEquals(Words(R.string.system_buffering, 40), words(RadioState(station = web, on = true, status = Status.BUFFERING, percent = 40)))
        assertEquals("the station is not to blame", Words(R.string.system_unplugged), words(plays.copy(status = Status.NO_SIGNAL, tuner = TunerState.LOST)))
        assertEquals("the memory still plays", null, words(plays.copy(tuner = TunerState.LOST)))
        assertEquals("short, as there is little room", Words(R.string.system_no_signal), words(plays.copy(status = Status.NO_SIGNAL_NO_DATA)))
        assertEquals(Words(R.string.system_going_online), words(plays.copy(status = Status.GOING_ONLINE, tuner = TunerState.LOST)))
        assertEquals(Words(R.string.system_muted), words(plays.copy(status = Status.MUTED, tuner = TunerState.LOST)))
        assertEquals(Words(R.string.system_connecting), words(RadioState(station = web, on = true, status = Status.CONNECTING)))
        assertEquals(Words(R.string.system_traffic_line, "Antenne"), words(plays.copy(traffic = a)))
        assertEquals(Words(R.string.system_scanning, 45), words(plays.copy(on = false, scan = ScanState(ScanPhase.RUNNING, percent = 45))))
    }
}
