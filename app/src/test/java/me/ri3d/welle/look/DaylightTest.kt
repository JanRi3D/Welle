package me.ri3d.welle.look

import me.ri3d.welle.data.Daytime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DaylightTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val noon = 1_000_000 * hour

    private fun light(half: Long, time: Long) = Daylight(SunDay(noon, half), noon + time)

    /** Follows a day from midnight to midnight by [Daylight.until] and tells each sky with the time it came, in minutes from noon. */
    private fun day(half: Long): List<Pair<Daytime, Long>> {
        val skies = ArrayList<Pair<Daytime, Long>>()
        var moment = noon - 12 * hour
        while (moment < noon + 12 * hour) {
            val light = Daylight(SunDay(noon, half), moment)
            if (skies.lastOrNull()?.first != light.sky) skies += light.sky to (moment - noon) / minute
            assertTrue(light.until > moment)
            // Nothing may change before the time it names.
            for (part in 1..9) {
                val between = Daylight(SunDay(noon, half), moment + (light.until - moment) * part / 10)
                assertEquals(light.sky, between.sky)
                assertEquals(light.sunIsUp, between.sunIsUp)
            }
            moment = light.until
        }
        return skies
    }

    @Test
    fun goesFromNightOverDawnAndDayToDusk() {
        assertEquals(
            listOf(Daytime.NIGHT to -720L, Daytime.DAWN to -400L, Daytime.DAY to -320L, Daytime.DUSK to 320L, Daytime.NIGHT to 400L),
            day(6 * hour),
        )
    }

    @Test
    fun theSunIsUpBetweenSunriseAndSunset() {
        assertFalse(light(6 * hour, -6 * hour - 1).sunIsUp)
        assertTrue(light(6 * hour, -6 * hour).sunIsUp)
        assertTrue(light(6 * hour, 6 * hour - 1).sunIsUp)
        assertFalse(light(6 * hour, 6 * hour).sunIsUp)
        assertEquals(noon + 6 * hour, light(6 * hour, 6 * hour - 5 * minute).until)
    }

    @Test
    fun aVeryShortDayIsDawnUntilNoonAndDuskAfter() {
        assertEquals(listOf(Daytime.NIGHT to -720L, Daytime.DAWN to -50L, Daytime.DUSK to 0L, Daytime.NIGHT to 50L), day(10 * minute))
    }

    @Test
    fun aVeryShortNightIsDuskUntilMidnightAndDawnAfter() {
        assertEquals(listOf(Daytime.DAWN to -720L, Daytime.DAY to -670L, Daytime.DUSK to 670L), day(12 * hour - 10 * minute))
    }

    @Test
    fun staysTheSameWhereTheSunDoes() {
        assertEquals(listOf(Daytime.NIGHT to -720L), day(0))
        assertEquals(listOf(Daytime.DAY to -720L), day(SunDay.HALF_DAY))
        assertFalse(light(0, 0).sunIsUp)
        // The last day began some seconds later than this one.
        assertTrue(light(SunDay.HALF_DAY, -12 * hour - 20_000).sunIsUp)
    }
}
