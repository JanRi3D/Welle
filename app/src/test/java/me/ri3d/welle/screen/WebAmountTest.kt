package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

class WebAmountTest {
    @Test
    fun `small amounts are in megabytes, large ones in gigabytes`() {
        assertEquals("0 MB", WebAmount.of(0, Locale.ENGLISH))
        assertEquals("412 MB", WebAmount.of(412_000_000, Locale.ENGLISH))
        assertEquals("999 MB", WebAmount.of(999_400_000, Locale.ENGLISH))
        assertEquals("1.0 GB", WebAmount.of(999_600_000, Locale.ENGLISH))
        assertEquals("1.1 GB", WebAmount.of(1_100_000_000, Locale.ENGLISH))
        assertEquals("1,1 GB", WebAmount.of(1_100_000_000, Locale.GERMAN))
    }

    @Test
    fun `months have names and begin on the day the listener chose`() {
        val december = WebMonth.of(GregorianCalendar(2026, Calendar.DECEMBER, 15).timeInMillis, Locale.ENGLISH)
        assertEquals("15 December", "${december.day} ${december.name}")
        assertEquals("15 November", december.before().run { "$day $name" })
        val january = WebMonth.of(GregorianCalendar(2027, Calendar.JANUARY, 1).timeInMillis, Locale.GERMAN)
        assertEquals("1 Januar", "${january.day} ${january.name}")
        assertEquals("1 Dezember", january.before().run { "$day $name" })
    }
}
