package me.ri3d.welle.radio

import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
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

/** A to Z the stations are: Deutschlandfunk, FIP, Fritz, Groove Salad, Inforadio, radioeins. */
class StepTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state

    private fun next() = radio.next().let { state.station }
    private fun previous() = radio.previous().let { state.station }

    private fun presets() {
        bench.library.setPreset(0, ONE.id)
        bench.library.setPreset(3, SALAD.id)
        bench.library.setPreset(20, DLF.id)
    }

    @Test
    fun `through the presets and around the end`() {
        presets()
        radio.play(ONE)
        assertEquals(SALAD, next())
        assertEquals(DLF, next())
        assertEquals(ONE, next())
        assertEquals(DLF, previous())
        assertEquals(SALAD, previous())
        assertTrue(state.on)
    }

    @Test
    fun `from a station that is no preset`() {
        presets()
        radio.play(FRITZ)
        assertEquals(ONE, next())
        radio.play(FRITZ)
        assertEquals(DLF, previous())
    }

    @Test
    fun `through all stations of the same kind`() {
        presets()
        bench.prefs.stepAll = true
        radio.play(FRITZ)
        assertEquals(INFO, next())
        assertEquals(ONE, next())
        assertEquals(DLF, next())
        assertEquals(FRITZ, next())
        assertEquals(DLF, previous())
        radio.play(SALAD)
        assertEquals(FIP, next())
        assertEquals(SALAD, next())
        assertEquals(FIP, previous())
    }

    @Test
    fun `one preset is not enough to step through`() {
        bench.library.setPreset(0, ONE.id)
        radio.play(ONE)
        assertEquals(DLF, next())
    }

    @Test
    fun `missing stations are passed over, unless they are presets`() {
        bench.library.setPreset(0, ONE.id)
        bench.library.setPreset(1, FRITZ.id)
        bench.library.merge(listOf(DLF, INFO, ONE), ScanMode.RENEW)
        val fritz = bench.library[FRITZ.id]!!
        assertTrue(fritz.missing)
        radio.play(ONE)
        assertEquals(fritz, next())
        // In the row of all stations it is passed over, but still known where it is.
        bench.prefs.stepAll = true
        assertEquals(INFO, next())
        assertEquals(DLF, previous())
    }

    @Test
    fun `the only station stays on`() {
        val bench = Bench(stations = listOf(ONE))
        bench.hear()
        bench.news()
        bench.engine.next()
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(ONE, bench.state.station)
    }

    @Test
    fun `without stations nothing happens`() {
        val bench = Bench(stations = emptyList())
        bench.engine.next()
        bench.engine.previous()
        bench.engine.play()
        bench.engine.toggle()
        bench.engine.live()
        assertNull(bench.state.station)
        assertFalse(bench.state.on)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `streams that are only passed are not opened`() {
        bench.prefs.stepAll = true
        bench.library.add(Station.web("Zebra", "http://zebra.example/live"))
        radio.play(FIP)
        bench.news()
        radio.next()
        bench.pass(0.2)
        radio.next()
        bench.pass(0.299)
        assertEquals(listOf("web close", "open 600 s 2500 ms", "open 600 s 2500 ms"), bench.news())
        assertEquals(Status.CONNECTING, state.status)
        bench.pass(0.001)
        assertEquals(listOf("web http://zebra.example/live MEDIUM"), bench.news())
    }

    @Test
    fun `a stream that was only passed is not opened after leaving for the antenna`() {
        presets()
        radio.play(ONE)
        radio.next()
        radio.next()
        bench.news()
        bench.pass(1)
        assertFalse(bench.news().any { it.startsWith("web") })
        assertEquals(DLF, state.station)
    }

    @Test
    fun `stepping ends a pause`() {
        presets()
        bench.hear(ONE)
        radio.pause()
        assertEquals(SALAD, next())
        assertTrue(state.on)
        assertFalse(bench.prefs.paused)
    }

    @Test
    fun `pausing at once on a stream that was stepped to`() {
        presets()
        radio.play(ONE)
        radio.next()
        radio.pause()
        bench.pass(5)
        assertEquals("http://ice.example/salad", bench.web.url)
        assertEquals(Status.PAUSED, state.status)
    }
}
