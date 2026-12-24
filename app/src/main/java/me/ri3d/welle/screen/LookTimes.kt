package me.ri3d.welle.screen

import me.ri3d.welle.data.Daytime
import me.ri3d.welle.look.Theme

/** The times of day to choose from. Horizon has four skies, a theme from a file only has colours for the day and for the night. */
internal object LookTimes {
    fun of(theme: Theme): List<Daytime> = Daytime.entries.filter { shown(it, theme) == it }

    /** The choice that is marked for a setting: with a theme from a file dawn is as the day, and dusk as the night. */
    fun shown(time: Daytime, theme: Theme): Daytime = when {
        theme.builtIn -> time
        time == Daytime.DAWN -> Daytime.DAY
        time == Daytime.DUSK -> Daytime.NIGHT
        else -> time
    }

    /** The colours at the left and at the right of a preview. */
    fun halves(time: Daytime): Pair<Daytime, Daytime> = when (time) {
        Daytime.SUN -> Daytime.DAY to Daytime.NIGHT
        Daytime.DEVICE -> Daytime.DAWN to Daytime.DUSK
        else -> time to time
    }
}
