package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Song
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.Bench.Companion.BERLIN
import me.ri3d.welle.radio.Bench.Companion.BRANDENBURG
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.GERMANY
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state
    private val scan get() = bench.state.scan
    private val ear get() = bench.tuner.listener!!
    private val nova = Bench.dab("Nova", 0x55, GERMANY)

    @Test
    fun `from the beginning to the end`() {
        bench.surf()
        bench.news()
        radio.setScanMode(ScanMode.ADD)
        radio.startScan()
        assertEquals(listOf("web close", "close", "let go", "scan 0"), bench.news())
        assertEquals(ScanState(ScanPhase.RUNNING, ScanMode.ADD), scan)
        assertFalse(state.on)
        assertEquals(Status.NONE, state.status)
        assertFalse(bench.prefs.paused)

        ear.scanning(10)
        assertEquals(10, scan.index)
        assertEquals(24, scan.percent)
        ear.found(nova)
        assertEquals(listOf(nova), scan.found)
        // The list stays as it was until the end.
        assertNull(bench.library[nova.id])
        ear.scanning(40)
        assertEquals(97, scan.percent)
        ear.found(DLF)
        ear.scanDone()
        assertEquals(ScanPhase.DONE, scan.phase)
        assertEquals(100, scan.percent)
        assertEquals(1, scan.fresh)
        assertEquals(nova, bench.library[nova.id])

        // The sound only made way for it.
        assertEquals(listOf("ask", "open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertTrue(state.on)
        assertEquals(SALAD, state.station)
        assertEquals(ScanPhase.DONE, scan.phase)
    }

    @Test
    fun `a scan that began in silence ends in silence`() {
        radio.startScan()
        ear.found(nova)
        ear.scanDone()
        bench.pass(60)
        assertFalse(state.on)

        // The first scan of all: nothing was chosen yet.
        val empty = Bench(stations = emptyList())
        empty.engine.startScan()
        empty.tuner.listener!!.found(nova)
        empty.tuner.listener!!.scanDone()
        assertEquals(nova, empty.state.station)
        assertFalse(empty.state.on)
    }

    @Test
    fun `whoever paused or listened elsewhere meanwhile is left alone`() {
        bench.surf()
        radio.startScan()
        radio.pause()
        ear.scanDone()
        assertFalse(state.on)
        assertTrue(bench.prefs.paused)

        bench.surf()
        radio.startScan()
        bench.focus.othersPlay = true
        ear.scanDone()
        assertFalse(state.on)
        bench.focus.othersPlay = false

        // Someone who listens during a scan goes on with it later, from silence or not.
        bench.surf()
        radio.startScan()
        radio.play(DLF)
        assertEquals(ScanPhase.PAUSED, scan.phase)
        radio.continueScan()
        ear.scanDone()
        assertTrue(state.on)
        assertEquals(DLF, state.station)
    }

    @Test
    fun `a station that the scan has removed cannot come back`() {
        bench.surf(SALAD)
        radio.play(DLF)
        radio.setScanMode(ScanMode.START_OVER)
        radio.startScan()
        ear.found(nova)
        ear.scanDone()
        assertNull(bench.library[DLF.id])
        // Another one takes its place, but does not start by itself.
        assertFalse(state.on)
    }

    @Test
    fun `a station in two ensembles is one station`() {
        radio.startScan()
        ear.found(FRITZ.copy(spots = listOf(BERLIN)))
        ear.found(ONE)
        ear.found(FRITZ.copy(spots = listOf(BRANDENBURG), kbps = 64))
        ear.found(FRITZ.copy(spots = listOf(BERLIN)))
        assertEquals(listOf(FRITZ, ONE), scan.found)
    }

    @Test
    fun `nothing found leaves the list alone`() {
        val before = bench.library.stations
        radio.setScanMode(ScanMode.START_OVER)
        radio.startScan()
        ear.scanDone()
        assertEquals(ScanPhase.DONE, scan.phase)
        assertEquals(0, scan.fresh)
        assertEquals(before, bench.library.stations)
    }

    @Test
    fun `it needs the tuner`() {
        bench.surf()
        bench.tuner.state = TunerState.STARTING
        val before = state.scan
        bench.news()
        radio.startScan()
        assertEquals(before, scan)
        assertEquals(emptyList<String>(), bench.news())
        assertTrue(state.on)
    }

    @Test
    fun `pause and go on`() {
        radio.startScan()
        ear.scanning(17)
        ear.found(nova)
        radio.pauseScan()
        assertEquals(ScanPhase.PAUSED, scan.phase)
        assertEquals(listOf("scan 0", "stop scan"), bench.news())
        // What was still on its way comes too late.
        ear.scanning(18)
        ear.found(DLF)
        ear.scanDone()
        assertEquals(17, scan.index)
        assertEquals(listOf(nova), scan.found)
        assertEquals(ScanPhase.PAUSED, scan.phase)
        radio.setScanMode(ScanMode.ADD)
        radio.continueScan()
        assertEquals(listOf("scan 17"), bench.news())
        assertEquals(ScanPhase.RUNNING, scan.phase)
        assertEquals(listOf(nova), scan.found)
        ear.scanDone()
        assertEquals(1, scan.fresh)
    }

    @Test
    fun `the mode can change during a scan`() {
        bench.library.setPreset(0, DLF.id)
        radio.startScan()
        radio.setScanMode(ScanMode.START_OVER)
        assertEquals(ScanMode.START_OVER, scan.mode)
        assertEquals("nothing happens before the end", DLF.id, bench.library.presets[0])
        ear.found(nova)
        ear.scanDone()
        assertEquals(listOf(nova.id), bench.library.stations.filter { !it.isWeb }.map { it.id })
        assertNull(bench.library.presets[0])
    }

    @Test
    fun `the mode can change after a scan`() {
        bench.library.setPreset(0, DLF.id)
        val stations = bench.library.stations
        fun dab() = bench.library.stations.filter { !it.isWeb }
        radio.startScan()
        ear.found(nova)
        ear.scanDone()
        assertEquals("a preset stays, although it was not found", listOf(DLF.copy(missing = true), nova), dab())
        bench.library.keep(Song("Sinnerman", "Nina Simone", "radioeins", 1))

        radio.setScanMode(ScanMode.START_OVER)
        assertEquals(listOf(nova), dab())
        assertNull(bench.library.presets[0])

        radio.setScanMode(ScanMode.ADD)
        assertEquals((stations + nova).map { it.id }.toSet(), bench.library.stations.map { it.id }.toSet())
        assertEquals(DLF.id, bench.library.presets[0])
        assertEquals(1, scan.fresh)
        assertEquals("Sinnerman", bench.library.songs.single().title)

        radio.discardScan()
        radio.setScanMode(ScanMode.START_OVER)
        assertEquals("only for the next scan", DLF.id, bench.library.presets[0])
    }

    @Test
    fun `discard returns to what played before`() {
        bench.hear(DLF)
        radio.setScanMode(ScanMode.ADD)
        radio.startScan()
        ear.scanning(5)
        ear.found(nova)
        radio.pauseScan()
        bench.news()
        radio.discardScan()
        assertEquals(ScanState(mode = ScanMode.ADD), scan)
        assertTrue(state.on)
        assertEquals("tune Deutschlandfunk 178352", bench.news().last())
        assertNull(bench.library[nova.id])
    }

    @Test
    fun `discard stays silent if it was silent before`() {
        radio.startScan()
        radio.discardScan()
        assertFalse(state.on)
        assertEquals(ScanPhase.READY, scan.phase)
        assertEquals(listOf("scan 0", "stop scan"), bench.news())
    }

    @Test
    fun `discard after a pause that the listener wanted`() {
        bench.hear(DLF)
        radio.startScan()
        radio.pause()
        assertEquals(Status.PAUSED, state.status)
        radio.discardScan()
        assertFalse(state.on)
    }

    @Test
    fun `the radio played, the scan was interrupted twice, and is discarded`() {
        bench.hear(DLF)
        radio.startScan()
        radio.pauseScan()
        radio.continueScan()
        radio.pauseScan()
        radio.discardScan()
        assertTrue(state.on)
    }

    @Test
    fun `play interrupts a scan`() {
        bench.hear(DLF)
        radio.startScan()
        ear.scanning(9)
        bench.news()
        radio.play()
        assertEquals(ScanPhase.PAUSED, scan.phase)
        assertEquals(listOf("stop scan", "ask", "open 600 s 600 ms", "tune Deutschlandfunk 178352"), bench.news())
        bench.player.sounds()
        bench.news()
        radio.discardScan()
        // It plays already.
        assertEquals(emptyList<String>(), bench.news())
        assertTrue(state.on)

        radio.startScan()
        radio.play(ONE)
        assertEquals(ScanPhase.PAUSED, scan.phase)
        radio.continueScan()
        assertFalse(state.on)
        assertEquals(ScanPhase.RUNNING, scan.phase)
        radio.discardScan()
        assertTrue(state.on)
        assertEquals(ONE, state.station)
    }

    @Test
    fun `the tuner goes away in the middle`() {
        radio.startScan()
        ear.scanning(20)
        ear.found(nova)
        bench.news()
        bench.tuner.becomes(TunerState.LOST)
        // Otherwise the tuner would go on by itself as soon as it is back.
        assertEquals(listOf("stop scan"), bench.news())
        assertEquals(ScanPhase.PAUSED, scan.phase)
        radio.continueScan()
        assertEquals(ScanPhase.PAUSED, scan.phase)
        bench.tuner.becomes(TunerState.READY)
        bench.news()
        assertEquals(ScanPhase.PAUSED, scan.phase)
        radio.continueScan()
        assertEquals(listOf("scan 20"), bench.news())
        assertEquals(listOf(nova), scan.found)
    }

    @Test
    fun `the tuner goes away and the scan is discarded`() {
        bench.hear(DLF)
        radio.startScan()
        bench.tuner.becomes(TunerState.LOST)
        radio.discardScan()
        assertTrue(state.on)
        assertEquals(Status.TUNING, state.status)
        bench.tuner.becomes(TunerState.READY)
        assertEquals(DLF, bench.tuner.station)
    }

    @Test
    fun `starting twice starts once`() {
        radio.startScan()
        ear.scanning(8)
        radio.startScan()
        assertEquals(8, scan.index)
        assertEquals(listOf("scan 0"), bench.news())
    }

    @Test
    fun `a second scan starts over`() {
        radio.startScan()
        ear.scanning(8)
        ear.found(nova)
        ear.scanDone()
        radio.startScan()
        assertEquals(ScanState(ScanPhase.RUNNING), scan)
    }

    @Test
    fun `continuing what is not paused does nothing`() {
        radio.continueScan()
        radio.pauseScan()
        assertEquals(ScanPhase.READY, scan.phase)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `the station is gone after the scan`() {
        val bench = Bench(stations = listOf(ONE, DLF, SALAD))
        bench.hear(ONE)
        bench.engine.startScan()
        bench.tuner.listener!!.found(DLF)
        bench.tuner.listener!!.scanDone()
        assertEquals(DLF, bench.state.station)
        assertFalse(bench.state.on)
        // What played before does not exist any more, so there is nothing to return to.
        bench.engine.discardScan()
        assertFalse(bench.state.on)
    }

    @Test
    fun `the first scan of all`() {
        val bench = Bench(stations = emptyList())
        assertNull(bench.state.station)
        bench.engine.startScan()
        bench.tuner.listener!!.found(ONE)
        bench.tuner.listener!!.found(DLF)
        assertNull(bench.state.station)
        bench.tuner.listener!!.scanDone()
        assertEquals(2, bench.state.scan.fresh)
        assertEquals(DLF, bench.state.station)
        bench.engine.play()
        assertEquals(DLF, bench.tuner.station)
    }

    @Test
    fun `closing the radio pauses the scan`() {
        radio.startScan()
        ear.scanning(3)
        radio.close()
        assertEquals(ScanPhase.PAUSED, scan.phase)
        assertEquals(listOf("scan 0", "stop scan", "release"), bench.news())
    }

    @Test
    fun `every channel has its percentage`() {
        radio.startScan()
        for (index in Band.channels.indices) {
            ear.scanning(index)
            assertTrue(scan.percent in 0..99)
        }
    }

    @Test
    fun `a scan does not list the same service of another name twice`() {
        radio.startScan()
        val first = Station("dab:abc", "First", Source.DAB, sid = 0xabc, spots = listOf(BERLIN))
        ear.found(first)
        ear.found(first.copy(name = "Second", spots = listOf(GERMANY)))
        assertEquals(listOf(first.copy(spots = listOf(BERLIN, GERMANY))), scan.found)
    }
}
