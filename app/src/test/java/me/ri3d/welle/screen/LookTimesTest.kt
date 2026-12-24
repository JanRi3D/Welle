package me.ri3d.welle.screen

import me.ri3d.welle.data.Daytime
import me.ri3d.welle.look.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTimesTest {
    private val horizon = Theme(Theme.HORIZON, "Horizon", emptyList(), 0, 0)
    private val dials = Theme("classic-dials", "Classic Dials", emptyList(), 0, 0)

    @Test
    fun `Horizon has all times of day, a theme from a file only its two halves`() {
        assertEquals(Daytime.entries, LookTimes.of(horizon))
        assertEquals(listOf(Daytime.SUN, Daytime.DEVICE, Daytime.NIGHT, Daytime.DAY), LookTimes.of(dials))
    }

    @Test
    fun `whatever is set, one of the choices is marked`() {
        for (theme in listOf(horizon, dials)) for (time in Daytime.entries) {
            assertTrue("$time with ${theme.name}", LookTimes.shown(time, theme) in LookTimes.of(theme))
        }
        assertEquals(Daytime.DUSK, LookTimes.shown(Daytime.DUSK, horizon))
        assertEquals(Daytime.NIGHT, LookTimes.shown(Daytime.DUSK, dials))
        assertEquals(Daytime.DAY, LookTimes.shown(Daytime.DAWN, dials))
    }

    @Test
    fun `only the times that change have two halves`() {
        assertEquals(Daytime.DAY to Daytime.NIGHT, LookTimes.halves(Daytime.SUN))
        assertEquals(Daytime.DAWN to Daytime.DUSK, LookTimes.halves(Daytime.DEVICE))
        for (time in Daytime.entries.drop(2)) assertEquals(time to time, LookTimes.halves(time))
    }
}
