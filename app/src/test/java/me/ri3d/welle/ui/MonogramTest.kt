package me.ri3d.welle.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonogramTest {
    @Test
    fun `stations have the letters of the design`() {
        val design = mapOf(
            "radioeins" to "r1", "Fritz" to "F", "rbb 88.8" to "88", "rbb24 Inforadio" to "24", "radio3" to "r3",
            "Deutschlandfunk" to "Dlf", "Bayern 1" to "B1",
        )
        for ((name, letters) in design) assertEquals(name, letters, Monogram.of(name))
    }

    @Test
    fun `a remark in brackets does not count`() {
        assertEquals("SG", Monogram.of("SomaFM Groove Salad (128k MP3)"))
        assertEquals("FI", Monogram.of("[HQ] FIP International"))
        assertEquals("R", Monogram.of("(Radio)"))
    }

    @Test
    fun `odd names still give something short`() {
        for (name in listOf("", " ", "...", "🎵 Musik", "1", "1000 Hits", "100,6 FluxFM", "ÄÖÜ", "a", "-", "Radio/TV", "東京FM", "N-JOY", "R.SH")) {
            val letters = Monogram.of(name)
            assertTrue("$name gives '$letters'", letters.length in 1..3 && letters.isNotBlank())
        }
    }
}
