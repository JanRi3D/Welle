package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class CarDatesTest {
    private val english = arrayOf("'Today', HH:mm", "'Yesterday', HH:mm", "d MMMM", "d MMMM yyyy")
    private val german = arrayOf("'Heute', HH:mm", "'Gestern', HH:mm", "d. MMMM", "d. MMMM yyyy")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int) = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, day, hour, minute)
    }.timeInMillis

    private fun dates(now: Long = at(2026, 12, 24, 14, 12), is24Hour: Boolean = true) = BackupDates(english, Locale.ENGLISH, is24Hour, now)

    @Test
    fun saysTheDayAsPeopleDo() {
        assertEquals("Today, 14:12", dates().name(at(2026, 12, 24, 14, 12)))
        assertEquals("Today, 00:00", dates().name(at(2026, 12, 24, 0, 0)))
        assertEquals("Yesterday, 23:59", dates().name(at(2026, 12, 23, 23, 59)))
        assertEquals("22 December", dates().name(at(2026, 12, 22, 14, 12)))
        assertEquals("3 October", dates().name(at(2026, 10, 3, 9, 0)))
        assertEquals("24 December 2025", dates().name(at(2025, 12, 24, 14, 12)))
    }

    @Test
    fun speaksGerman() {
        val dates = BackupDates(german, Locale.GERMAN, true, at(2026, 12, 24, 14, 12))
        assertEquals("Heute, 09:05", dates.name(at(2026, 12, 24, 9, 5)))
        assertEquals("Gestern, 18:40", dates.name(at(2026, 12, 23, 18, 40)))
        assertEquals("3. März", dates.name(at(2026, 3, 3, 9, 0)))
        assertEquals("3. März 2024", dates.name(at(2024, 3, 3, 9, 0)))
    }

    @Test
    fun yesterdayMayBeInAnotherYear() {
        val dates = dates(now = at(2027, 1, 1, 8, 0))
        assertEquals("Yesterday, 18:40", dates.name(at(2026, 12, 31, 18, 40)))
        assertEquals("30 December 2026", dates.name(at(2026, 12, 30, 18, 40)))
        assertEquals("1 January 2026", dates.name(at(2026, 1, 1, 8, 0)))
    }

    /** Car radios start with a clock from the past until the network or the GPS sets it. */
    @Test
    fun aBackupMayComeFromTheFuture() {
        assertEquals("25 December", dates().name(at(2026, 12, 25, 14, 12)))
        assertEquals("24 December 2026", dates(now = at(1970, 1, 1, 0, 1)).name(at(2026, 12, 24, 14, 12)))
    }

    @Test
    fun knowsTheClockWithTwelveHours() {
        assertEquals("Today, 2:12\u00a0PM", dates(is24Hour = false).name(at(2026, 12, 24, 14, 12)))
    }

    @Test
    fun tellsBackupsOfOneDayApart() {
        val all = listOf(at(2026, 12, 24, 14, 12), at(2026, 12, 12, 18, 40), at(2026, 12, 12, 9, 5), at(2026, 10, 3, 9, 0), at(2025, 12, 12, 9, 5))
        assertEquals(listOf("Today, 14:12", "12 December, 18:40", "12 December, 09:05", "3 October", "12 December 2025"), all.map { dates().name(it, all) })
        // One that was picked from elsewhere.
        assertEquals("3 October, 10:00", dates().name(at(2026, 10, 3, 10, 0), all))
    }

    /** The place is written beside the name, and the time would be the same. */
    @Test
    fun theSameBackupOnAStickNeedsNoTime() {
        val at = at(2026, 12, 12, 18, 40)
        assertEquals("12 December", dates().name(at, listOf(at, at)))
    }
}
