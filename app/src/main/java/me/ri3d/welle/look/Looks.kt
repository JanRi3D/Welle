package me.ri3d.welle.look

import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.PickedFile

/** One set of colours in a theme, such as "Walnut". */
class ThemeSet(val name: String, val palette: Palette)

/** A theme from a file. The listener picks one of its sets for the day and one for the night. */
class Theme(val id: String, val name: String, val sets: List<ThemeSet>, val day: Int, val night: Int) {
    val builtIn get() = id == HORIZON

    companion object {
        /** The theme that is always there. It has no sets to choose from but four skies, see [Skies]. */
        const val HORIZON = "horizon"
    }
}

/** What came of opening a theme file. */
sealed class ThemeFile {
    class Good(val theme: Theme) : ThemeFile()

    /** Its text is too close in colour to the background. */
    object HardToRead : ThemeFile()
    object NoTheme : ThemeFile()
}

/** Which colours the radio has: by theme, time of day and the chosen accent. For the main thread. */
interface Looks {
    /** The colours right now. */
    val palette: Palette

    /** The sun is down, so pictures get darker if the listener wants that. */
    val isNight: Boolean

    /** Tells the new colours. */
    val changes: Changes<Palette>

    /** The colours the current theme has at some time of day, for the previews. [Daytime.SUN] and [Daytime.DEVICE] give those by day. */
    fun preview(daytime: Daytime, theme: Theme = this.theme): Palette

    /** Horizon first, then the others in the order they were opened. */
    val themes: List<Theme>

    /** The one in use. */
    val theme: Theme

    fun read(file: PickedFile, done: (ThemeFile) -> Unit)

    /** Adds a theme that was read, or replaces the one with the same id, and uses it. */
    fun add(theme: Theme)
    fun use(theme: Theme)
    fun remove(theme: Theme)

    /** Chooses the set of the current theme for the day and for the night. */
    fun choose(day: Int, night: Int)

    /** Writes a theme to the Download folder and tells the name of the file. */
    fun save(theme: Theme, done: (name: String?) -> Unit)
}
