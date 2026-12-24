package me.ri3d.welle.screen

import me.ri3d.welle.data.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class StationSongTimesTest {
    private val zone = TimeZone.getDefault()

    @Before
    fun berlin() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))

    @After
    fun back() = TimeZone.setDefault(zone)

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0) = Calendar.getInstance().run {
        clear()
        set(year, month - 1, day, hour, minute)
        timeInMillis
    }

    private fun english(now: Long, clock: String = "HH:mm") =
        StationSongTimes(now, "Today, %1\$s", "Yesterday, %1\$s", "d MMMM", "d MMMM yyyy", clock, Locale.ENGLISH)

    private fun german(now: Long) = StationSongTimes(now, "Heute, %1\$s", "Gestern, %1\$s", "d. MMMM", "d. MMMM yyyy", "HH:mm", Locale.GERMAN)

    @Test
    fun `days have names, and later only a date`() {
        val times = english(at(2026, 12, 24, 14, 12))
        assertEquals("Today, 14:05", times.of(at(2026, 12, 24, 14, 5)))
        assertEquals("Today, 00:00", times.of(at(2026, 12, 24)))
        assertEquals("Yesterday, 23:59", times.of(at(2026, 12, 23, 23, 59)))
        assertEquals("Yesterday, 00:00", times.of(at(2026, 12, 23)))
        assertEquals("22 December", times.of(at(2026, 12, 22, 23, 59)))
        assertEquals("1 January", times.of(at(2026, 1, 1)))
        assertEquals("31 December 2025", times.of(at(2025, 12, 31, 23, 59)))
    }

    @Test
    fun `German has its own words and months`() {
        val times = german(at(2026, 3, 5, 9))
        assertEquals("Heute, 08:21", times.of(at(2026, 3, 5, 8, 21)))
        assertEquals("Gestern, 19:47", times.of(at(2026, 3, 4, 19, 47)))
        assertEquals("1. März", times.of(at(2026, 3, 1)))
    }

    @Test
    fun `yesterday is a day of another year on 1 January`() {
        assertEquals("Yesterday, 18:40", english(at(2027, 1, 1, 8)).of(at(2026, 12, 31, 18, 40)))
    }

    @Test
    fun `days with 23 and 25 hours are whole days`() {
        // The clocks go forward on 29 March 2026 and back on 25 October 2026.
        assertEquals("Yesterday, 00:30", english(at(2026, 3, 30, 0, 10)).of(at(2026, 3, 29, 0, 30)))
        assertEquals("28 March", english(at(2026, 3, 30, 0, 10)).of(at(2026, 3, 28, 23, 30)))
        assertEquals("Yesterday, 00:30", english(at(2026, 10, 26, 23, 50)).of(at(2026, 10, 25, 0, 30)))
        assertEquals("24 October", english(at(2026, 10, 26, 23, 50)).of(at(2026, 10, 24, 23, 30)))
    }

    @Test
    fun `a clock that was set back does not make a song disappear`() {
        assertEquals("2 May 2027", english(at(2026, 12, 24, 14, 12)).of(at(2027, 5, 2)))
    }

    @Test
    fun `the clock can have twelve hours`() {
        assertEquals("Today, 2:05 PM", english(at(2026, 12, 24, 14, 12), "h:mm a").of(at(2026, 12, 24, 14, 5)))
    }

    @Test
    fun `the file has a line for each song`() {
        val now = at(2026, 12, 24, 14, 12)
        val songs = listOf(
            Song("Long Way Home", "Night Drive", "radioeins", at(2026, 12, 24, 14, 5)),
            Song("News", "", "", at(2025, 8, 3, 7, 0)),
        )
        assertEquals("Night Drive – Long Way Home (radioeins, 24 December 2026, 14:05)\nNews (3 August 2025, 07:00)\n", english(now).list(songs))
    }
}
