package me.ri3d.welle.look

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.SimpleTimeZone
import java.util.TimeZone

class TownsTest {
    private val now = utc("2026-12-24 12:00")

    private fun typical(id: String) = Towns.typical(TimeZone.getTimeZone(id), now)

    @Test
    fun knowsCommonZones() {
        assertEquals(Position(52.5, 13.4), typical("Europe/Berlin"))
        assertEquals(Position(-33.9, 151.2), typical("Australia/Sydney"))
        assertEquals(Position(-34.6, -58.4), typical("America/Argentina/Buenos_Aires"))
    }

    @Test
    fun allTownsFitTheirClock() {
        for (id in TimeZone.getAvailableIDs().filter { '/' in it }) {
            val zone = TimeZone.getTimeZone(id)
            val place = Towns.typical(zone, now)
            val sunTime = place.longitude / 15 * 3_600_000
            assertTrue("$id $place", Math.abs(sunTime - zone.rawOffset) <= 3.3 * 3_600_000)
            assertTrue("$id $place", place.latitude in -80.0..80.0)
        }
    }

    @Test
    fun takesTheLongitudeFromTheClock() {
        assertEquals(Position(45.0, 15.0), typical("GMT+01:00"))
        assertEquals(Position(45.0, -52.5), typical("GMT-03:30"))
    }

    @Test
    fun findsTheHalfOfTheEarthByTheSummerTime() {
        val hour = 3_600_000
        val south = SimpleTimeZone(4 * hour, "South", 9, 1, 0, 0, 2, 1, 0, 0)
        val north = SimpleTimeZone(4 * hour, "North", 2, 1, 0, 0, 9, 1, 0, 0)
        for (date in listOf("2026-01-01 00:00", "2026-07-01 12:00", "2026-12-31 23:00", "2031-04-05 06:07")) {
            assertEquals(Position(-45.0, 60.0), Towns.typical(south, utc(date)))
            assertEquals(Position(45.0, 60.0), Towns.typical(north, utc(date)))
        }
    }

    @Test
    fun aZoneWithoutANameIsNoTrouble() {
        assertEquals(Position(45.0, 30.0), Towns.typical(SimpleTimeZone(2 * 3_600_000, ""), now))
    }
}
