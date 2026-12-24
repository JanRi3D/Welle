package me.ri3d.welle.radio

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.radio.Bench.Companion.BRANDENBURG
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationChoiceTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state

    private fun begins(vararg prefs: Pair<String, String>, slots: Map<Int, String> = emptyMap()): RadioState {
        val library = Library(null)
        listOf(ONE, FRITZ, DLF).forEach(library::add)
        for ((slot, id) in slots) library.setPreset(slot, id)
        return Bench(Prefs(Prefs.Memory(mapOf(*prefs))), library, emptyList()).state
    }

    @Test
    fun `the last station, else the first preset, else the first station`() {
        assertEquals(ONE, begins("lastStation" to ONE.id, slots = mapOf(3 to FRITZ.id)).station)
        assertEquals(FRITZ, begins("lastStation" to "dab:gone", slots = mapOf(9 to ONE.id, 3 to FRITZ.id)).station)
        assertEquals(DLF, begins("lastStation" to "dab:gone").station)
        assertEquals(DLF, begins().station)
        assertNull(Bench(stations = emptyList()).state.station)
        assertFalse(begins().on)
        assertEquals(Status.NONE, begins().status)
    }

    @Test
    fun `where the station can be received is known from the beginning`() {
        assertEquals(DLF.spots[0], state.spot)
    }

    @Test
    fun `the first station of all is chosen`() {
        val bench = Bench(stations = emptyList())
        bench.library.add(SALAD)
        assertEquals(SALAD, bench.state.station)
        bench.library.add(DLF)
        assertEquals(SALAD, bench.state.station)
        assertFalse(bench.state.on)
    }

    @Test
    fun `a station that is removed while it plays`() {
        bench.library.setPreset(5, FRITZ.id)
        bench.hear(ONE)
        bench.news()
        bench.library.remove(ONE.id)
        assertEquals(FRITZ, state.station)
        assertFalse(state.on)
        assertEquals(Status.NONE, state.status)
        assertEquals(listOf("stop", "close", "let go"), bench.news())
        bench.player.sounds()
        bench.pass(300)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a web station that is removed while it connects`() {
        radio.play(SALAD)
        val ear = bench.web.ear!!
        bench.library.remove(SALAD.id)
        bench.news()
        ear.connected(StreamInfo("MP3", 128))
        ear.failed()
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(DLF, state.station)
    }

    @Test
    fun `other stations come and go without disturbing`() {
        bench.hear(ONE)
        bench.news()
        bench.library.remove(DLF.id)
        bench.library.setPreset(0, ONE.id)
        bench.library.merge(listOf(ONE), ScanMode.RENEW)
        assertEquals(emptyList<String>(), bench.news())
        assertTrue(state.on)
        assertEquals(ONE, state.station)
    }

    @Test
    fun `a station gets another name and frequency while it plays`() {
        bench.hear(ONE)
        bench.news()
        val other = ONE.copy(name = "radioeins vom rbb", spots = listOf(BRANDENBURG))
        bench.library.add(other)
        assertEquals(other, state.station)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.NONE, state.status)
        // The old frequency is still tuned. When it fails, the new one is the best there is.
        bench.player.sounds(false)
        bench.pass(7)
        assertEquals(listOf("tune radioeins vom rbb 211648"), bench.news())
    }

    @Test
    fun `the last station gone and there is none left`() {
        val bench = Bench(stations = listOf(ONE))
        bench.hear(ONE)
        bench.library.remove(ONE.id)
        assertNull(bench.state.station)
        assertFalse(bench.state.on)
        assertNull(bench.state.spot)
    }

    @Test
    fun `restored settings bring their station`() {
        bench.prefs.replaceAll(mapOf("lastStation" to SALAD.id, "volume" to "20"))
        assertEquals(SALAD, state.station)
        assertEquals(20, Math.round(bench.player.volume * 100))
        assertFalse(state.on)
    }

    @Test
    fun `restored settings do not disturb what plays`() {
        bench.hear(ONE)
        bench.news()
        bench.prefs.replaceAll(mapOf("lastStation" to SALAD.id))
        assertEquals(ONE, state.station)
        assertTrue(state.on)
        assertEquals(emptyList<String>(), bench.news())
    }
}
