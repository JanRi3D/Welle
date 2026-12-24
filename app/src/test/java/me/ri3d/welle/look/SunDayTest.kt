package me.ri3d.welle.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class SunDayTest {
    private val berlin = Position(52.52, 13.405)
    private val sydney = Position(-33.869, 151.209)
    private val reykjavik = Position(64.147, -21.943)
    private val tromso = Position(69.649, 18.955)

    /** [rise] and [set] are what almanacs say, in universal time. */
    private fun check(place: Position, noonish: String, rise: String, set: String) {
        val day = SunDay.at(utc(noonish), place)
        assertClose(rise, day.noon - day.half)
        assertClose(set, day.noon + day.half)
    }

    private fun assertClose(expected: String, actual: Long) {
        val minutes = Math.abs(actual - utc(expected)) / 60_000.0
        assertTrue("$minutes minutes away from $expected", minutes < 3)
    }

    @Test
    fun knowsTheSunOverBerlin() {
        check(berlin, "2026-03-20 12:00", "2026-03-20 05:09", "2026-03-20 17:19")
        check(berlin, "2026-06-21 12:00", "2026-06-21 02:43", "2026-06-21 19:33")
        check(berlin, "2026-12-21 12:00", "2026-12-21 07:15", "2026-12-21 14:54")
    }

    @Test
    fun knowsTheSunInTheSouth() {
        check(sydney, "2026-06-21 02:00", "2026-06-20 21:00", "2026-06-21 06:54")
        check(sydney, "2026-12-21 02:00", "2026-12-20 18:41", "2026-12-21 09:05")
    }

    @Test
    fun knowsTheLongAndTheShortDaysOfIceland() {
        check(reykjavik, "2026-06-21 13:00", "2026-06-21 02:55", "2026-06-22 00:04")
        check(reykjavik, "2026-12-21 13:00", "2026-12-21 11:22", "2026-12-21 15:29")
    }

    @Test
    fun knowsWhereTheSunStaysUpOrDownForWeeks() {
        fun half(day: String) = SunDay.at(utc("$day 11:00"), tromso).half
        assertEquals(SunDay.HALF_DAY, half("2026-05-20"))
        assertEquals(SunDay.HALF_DAY, half("2026-06-21"))
        assertEquals(SunDay.HALF_DAY, half("2026-07-24"))
        assertEquals(0L, half("2026-12-01"))
        assertEquals(0L, half("2026-12-21"))
        assertEquals(0L, half("2026-01-12"))
        for (day in listOf("2026-01-18", "2026-05-14", "2026-07-29", "2026-11-24")) assertTrue(day, half(day) in 1 until SunDay.HALF_DAY)
    }

    @Test
    fun everyMomentHasItsDay() {
        for (place in listOf(berlin, sydney, reykjavik, tromso, Position(1.9, -157.4), Position(-16.5, 179.9), Position(-16.5, -179.9), Position(90.0, 0.0), Position(-90.0, 0.0))) {
            var moment = utc("2026-01-01 00:00")
            var before = SunDay.at(moment, place).noon
            while (moment < utc("2027-01-02 00:00")) {
                val day = SunDay.at(moment, place)
                assertTrue(moment < day.noon + SunDay.HALF_DAY)
                assertTrue(moment >= day.noon - SunDay.HALF_DAY - 60_000)
                assertTrue(day.noon >= before)
                before = day.noon
                moment += 47 * 60_000
            }
        }
    }

    @Test
    fun anUnsetClockMakesDayFromSevenToNineteen() {
        val zone = TimeZone.getTimeZone("Europe/Berlin") // One hour ahead in 1970.
        for (moment in listOf("1970-01-01 00:00", "1970-01-01 06:30", "1970-01-01 12:00", "1970-01-01 23:59")) {
            val day = SunDay.byClock(utc(moment), zone)
            assertEquals(utc("1970-01-01 12:00"), day.noon)
            assertEquals(6 * 3_600_000L, day.half)
        }
        assertEquals(utc("1970-01-02 12:00"), SunDay.byClock(utc("1970-01-02 00:00"), zone).noon)
        assertEquals(utc("1969-12-31 12:00"), SunDay.byClock(utc("1969-12-31 23:30"), zone).noon)
    }
}
