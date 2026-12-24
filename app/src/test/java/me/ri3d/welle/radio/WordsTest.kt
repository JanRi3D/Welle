package me.ri3d.welle.radio

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.radio.Bench.Companion.DLF
import me.ri3d.welle.radio.Bench.Companion.ONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordsTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state
    private val song = RadioText("Nina Simone: Sinnerman", "Sinnerman", "Nina Simone")
    private val slide = Slide(ByteArray(3), 1)

    private fun hearSong() {
        bench.hear(ONE)
        bench.player.listener!!.text(song)
        bench.player.listener!!.slide(slide)
    }

    @Test
    fun `text and picture come from the player`() {
        hearSong()
        assertEquals(song, state.text)
        assertEquals(slide, state.slide)
        assertEquals("radioeins", state.song(1)?.station)
        bench.player.listener!!.text(null)
        assertNull(state.text)
        assertEquals(slide, state.slide)
    }

    @Test
    fun `a station that only says its name says nothing`() {
        hearSong()
        bench.player.listener!!.text(RadioText("RADIOEINS"))
        assertNull(state.text)
        bench.player.listener!!.text(RadioText("radioeins am Morgen"))
        assertEquals("radioeins am Morgen", state.text?.text)
    }

    @Test
    fun `they stay during a pause and go with the station`() {
        hearSong()
        radio.pause()
        assertEquals(song, state.text)
        assertEquals(slide, state.slide)
        radio.play()
        assertEquals(song, state.text)
        radio.play(DLF)
        assertNull(state.text)
        assertNull(state.slide)
    }

    @Test
    fun `without a memory they stay during a pause, too`() {
        bench.prefs.goBack = 0
        hearSong()
        radio.pause()
        assertEquals(song, state.text)
        radio.play()
        assertNull(state.text)
    }

    @Test
    fun `they go when the radio is closed`() {
        hearSong()
        radio.close()
        assertNull(state.text)
        assertNull(state.slide)
    }
}
