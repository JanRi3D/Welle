package me.ri3d.welle.look

import android.content.Context
import android.util.Log
import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Storage
import me.ri3d.welle.data.errands
import me.ri3d.welle.data.parseJson
import me.ri3d.welle.data.readUpTo
import me.ri3d.welle.data.textOf
import java.io.File

/**
 * The colours by theme, time of day and accent. "With the sun" goes by the last position the device
 * knows, or by a town that is typical for its time zone.
 *
 * The themes the listener opened lie in [folder], one file each. [changes] also tells when only
 * [isNight] changed; the palette is the same then.
 */
class SkyLooks internal constructor(
    private val prefs: Prefs,
    folder: File,
    private val storage: Storage,
    private val loop: Loop,
    private val now: () -> Long,
    private val device: Surroundings,
    private val work: (() -> Unit) -> Unit,
) : Looks {
    constructor(context: Context, prefs: Prefs, folder: File, storage: Storage, loop: Loop, now: () -> Long) :
        this(prefs, folder, storage, loop, now, Device(context), errands("themes"))

    private val shelf = ThemeShelf(folder)
    private var opened = if (folder.isDirectory) shelf.load() else bundled()

    private var position: Position? = null

    /** On the clock of [loop]. */
    private var askedAt: Long? = null
    private var alarm = NO_ALARM

    override val changes = Changes<Palette>()

    override val themes get() = listOf(HORIZON) + opened.map { if (it.theme.id == theme.id) theme else it.theme }

    override var theme = HORIZON
        private set
    override var isNight = false
        private set
    override var palette = preview(Daytime.DAY)
        private set

    init {
        update()
        prefs.changes += { if (it in LOOK) update() }
        device.watch(::update)
    }

    /**
     * For the activity: the night mode of the system changed, or the listener allowed Welle to see the
     * position.
     */
    fun configurationChanged() {
        askedAt = null
        update()
    }

    /** Reads the themes again after a backup brought back others. */
    fun reload() {
        opened = shelf.load()
        update()
    }

    /** The themes that come with the app. From the first start on they are like those the listener opens, and can be removed, too. */
    private fun bundled(): List<ThemeShelf.Opened> {
        val themes = device.themes().mapNotNull { ThemeText.read(parseJson(it), "") as? ThemeFile.Good }.map { ThemeShelf.Opened(it.theme, 0) }
        work { themes.forEach(shelf::save) }
        return themes
    }

    override fun preview(daytime: Daytime, theme: Theme): Palette = when {
        !theme.builtIn -> theme.sets[if (daytime == Daytime.NIGHT || daytime == Daytime.DUSK) theme.night else theme.day].palette
        daytime == Daytime.NIGHT -> Skies.NIGHT.with(prefs.accent)
        daytime == Daytime.DUSK -> Skies.DUSK.with(prefs.accent)
        daytime == Daytime.DAWN || daytime == Daytime.DEVICE -> Skies.DAWN.with(prefs.accent)
        else -> Skies.DAY.with(prefs.accent)
    }

    override fun read(file: PickedFile, done: (ThemeFile) -> Unit) = work {
        val result = try {
            ThemeText.read(file.open().use { it.readUpTo(ThemeText.LONGEST_FILE) }?.let { parseJson(textOf(it)) }, file.name)
        } catch (e: Exception) { // Whatever the app that has the file throws.
            Log.w("Welle", "The theme file cannot be read: $e")
            ThemeFile.NoTheme
        }
        loop.post { done(result) }
    }

    override fun add(theme: Theme) {
        if (!theme.builtIn) {
            val old = opened.find { it.theme.id == theme.id }
            val new = ThemeShelf.Opened(theme, old?.place ?: ((opened.maxOfOrNull { it.place } ?: 0) + 1))
            opened = if (old == null) opened + new else opened.map { if (it === old) new else it }
            work { shelf.save(new) }
        }
        use(theme)
    }

    override fun use(theme: Theme) {
        prefs.theme = choice(theme)
        update()
    }

    override fun remove(theme: Theme) {
        if (theme.builtIn) return
        opened = opened.filter { it.theme.id != theme.id }
        work { shelf.remove(theme) }
        if (this.theme.id == theme.id) use(HORIZON)
    }

    override fun choose(day: Int, night: Int) {
        if (!theme.builtIn) add(theme.with(day, night))
    }

    override fun save(theme: Theme, done: (name: String?) -> Unit) {
        val text = ThemeText.write(if (theme.builtIn) horizon(prefs.accent) else theme)
        storage.save(Folder.DOWNLOAD, "${theme.id}.json", "application/json", { it.write(text.toByteArray()) }, done)
    }

    /** Works out the colours of this moment, tells if they changed, and comes back when the next change is due. */
    private fun update() {
        alarm()
        val oldPalette = palette
        val wasNight = isNight
        theme = opened.map { it.theme }.find { it.id == prefs.theme.substringBefore('/') }?.let(::chosen) ?: HORIZON
        val moment = now()
        val light = if (prefs.daytime == Daytime.SUN) daylight(moment) else null
        val sky = when {
            light != null -> light.sky
            prefs.daytime == Daytime.DEVICE -> if (device.isDark) Daytime.DUSK else Daytime.DAWN
            else -> prefs.daytime
        }
        isNight = if (light != null) !light.sunIsUp else sky == Daytime.NIGHT || sky == Daytime.DUSK
        // A theme from a file has no dawn and no dusk, so it changes with the sun itself.
        palette = preview(if (theme.builtIn) sky else if (isNight) Daytime.NIGHT else Daytime.DAY)
        alarm = if (light == null) NO_ALARM else loop.later((light.until - moment).coerceIn(1000, HOUR), ::update)
        if (palette != oldPalette || isNight != wasNight) changes.tell(palette)
    }

    private fun daylight(moment: Long) =
        Daylight(if (moment < CLOCK_IS_SET) SunDay.byClock(moment, device.zone) else SunDay.at(moment, place(moment)), moment)

    /** Asks the device at most once an hour. */
    private fun place(moment: Long): Position {
        val asked = askedAt
        if (asked == null || loop.now - asked >= HOUR) {
            askedAt = loop.now
            position = device.position() ?: position
        }
        return position ?: Towns.typical(device.zone, moment)
    }

    /** How [Prefs.theme] names a theme: "classic-dials/Ivory/Walnut", with the sets for the day and the night. */
    private fun choice(theme: Theme) =
        if (theme.builtIn) theme.id else "${theme.id}/${theme.sets[theme.day].name}/${theme.sets[theme.night].name}"

    /** The theme with the sets that [Prefs.theme] names, as far as it still has them. */
    private fun chosen(theme: Theme): Theme {
        for (day in theme.sets.indices) for (night in theme.sets.indices) {
            val chosen = theme.with(day, night)
            if (choice(chosen) == prefs.theme) return chosen
        }
        return theme
    }

    private fun Theme.with(day: Int, night: Int) = Theme(id, name, sets, day.coerceIn(sets.indices), night.coerceIn(sets.indices))

    /** Horizon as a file can hold it: its four skies are the sets. */
    private fun horizon(accent: Accent): Theme {
        val skies = listOf("Dawn" to Skies.DAWN, "Day" to Skies.DAY, "Dusk" to Skies.DUSK, "Night" to Skies.NIGHT)
        return Theme(Theme.HORIZON, HORIZON.name, skies.map { (name, sky) -> ThemeSet(name, sky.with(accent)) }, day = 1, night = 3)
    }

    private companion object {
        val HORIZON = Theme(Theme.HORIZON, "Horizon", emptyList(), 0, 0)
        val NO_ALARM: () -> Unit = {}
        val LOOK = setOf(Prefs::daytime.name, Prefs::accent.name, Prefs::theme.name)
        const val HOUR = 3_600_000L

        /** The year 2025. Car radios wake up in 1970 or in the year they were made until something tells them the time. */
        const val CLOCK_IS_SET = 1_735_689_600_000L
    }
}
