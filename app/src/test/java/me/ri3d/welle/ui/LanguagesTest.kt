package me.ri3d.welle.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguagesTest {
    private fun spoken(vararg device: Locale) = Languages.spoken(device.toList())

    @Test
    fun keepsTheCountryOfTheDevice() {
        assertEquals(Locale("de", "AT"), spoken(Locale("de", "AT")))
        assertEquals(Locale.UK, spoken(Locale.UK, Locale.GERMANY))
    }

    @Test
    fun takesTheNextLanguageOrEnglish() {
        assertEquals(Locale.GERMANY, spoken(Locale.FRANCE, Locale.GERMANY, Locale.US))
        assertEquals(Locale.ENGLISH, spoken(Locale.FRANCE))
        assertEquals(Locale.ENGLISH, spoken())
    }
}
