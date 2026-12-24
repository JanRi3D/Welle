package me.ri3d.welle.look

import me.ri3d.welle.data.Station
import me.ri3d.welle.data.begin
import org.json.JSONObject

/**
 * Themes as text files that a person can read and change:
 *
 *     {
 *       "name": "Classic Dials",
 *       "day": "Ivory",
 *       "night": "Walnut",
 *       "sets": [
 *         {"name": "Walnut", "sky": "#2A2019", "ground": "#1D1510", "text": "#F6ECD6", "muted": "#C2B08F",
 *          "button": "#382E26", "edge": "#4A3A2B", "main": "#F2542D"},
 *         ...
 *       ]
 *     }
 *
 * A set may also have "onMain", the colour of what is written on the main button; without it, a
 * colour that can be read is chosen. "day" and "night" name the sets to begin with.
 */
internal object ThemeText {
    /** In bytes. A real one has about 4000. */
    const val LONGEST_FILE = 200_000

    private const val MOST_SETS = 12
    private const val LONGEST_NAME = 40

    /** 42 % */
    private const val TICK = 107

    /** [fileName] helps out when the theme has no name. */
    fun read(json: JSONObject?, fileName: String): ThemeFile {
        val list = json?.optJSONArray("sets") ?: return ThemeFile.NoTheme
        val sets = ArrayList<ThemeSet>()
        for (i in 0 until minOf(list.length(), MOST_SETS)) {
            val set = list.optJSONObject(i) ?: return ThemeFile.NoTheme
            val palette = palette(set) ?: return ThemeFile.NoTheme
            sets += ThemeSet(free(name(set, "name").ifEmpty { "${i + 1}" }, sets), palette)
        }
        if (sets.isEmpty()) return ThemeFile.NoTheme
        if (!sets.all { isReadable(it.palette) }) return ThemeFile.HardToRead
        val name = name(json, "name").ifEmpty { fileName.substringBeforeLast('.').begin(LONGEST_NAME).trim() }
        val day = chosen(json, "day", sets, light = true)
        val night = chosen(json, "night", sets, light = false)
        return ThemeFile.Good(Theme(idOf(name), name, sets, day, night))
    }

    /** [place] is kept in the files of opened themes, see [ThemeShelf]. */
    fun write(theme: Theme, place: Int? = null): String = buildString {
        fun line(depth: Int, key: String, value: String) {
            append("  ".repeat(depth)).append(JSONObject.quote(key)).append(": ").append(value).append(",\n")
        }
        append("{\n")
        line(1, "name", JSONObject.quote(theme.name))
        line(1, "day", JSONObject.quote(theme.sets[theme.day].name))
        line(1, "night", JSONObject.quote(theme.sets[theme.night].name))
        if (place != null) line(1, "place", "$place")
        append("  \"sets\": [\n")
        theme.sets.forEachIndexed { i, set ->
            append("    {\n")
            line(3, "name", JSONObject.quote(set.name))
            val colours = colours(set.palette)
            for ((key, colour) in colours) line(3, key, "\"${colourText(colour)}\"")
            setLength(length - 2)
            append("\n    }").append(if (i < theme.sets.lastIndex) ",\n" else "\n")
        }
        append("  ]\n}\n")
    }

    /** "classic-dials" for "Classic Dials". Its file has this name, too. */
    fun idOf(name: String): String {
        val id = Station.plain(name).replace("ß", "ss").replace(Regex("[^a-z0-9]+"), "-").trim('-')
        return when (id) {
            "" -> "theme-" + Integer.toHexString(name.hashCode())
            Theme.HORIZON -> "$id-2" // There is only one that is built in.
            else -> id
        }
    }

    private fun palette(set: JSONObject): Palette? {
        fun find(key: String) = colour(set.optString(key))
        val sky = find("sky") ?: return null
        val text = find("text") ?: return null
        val edge = find("edge") ?: return null
        val main = find("main") ?: return null
        return Palette(
            sky = sky,
            ground = find("ground") ?: return null,
            fg = text,
            muted = find("muted") ?: return null,
            well = find("button") ?: return null,
            edge = edge,
            line = edge,
            tick = faint(text, TICK),
            main = main,
            ink = find("onMain") ?: inkOn(main),
            light = luminance(sky) > luminance(text),
        )
    }

    private fun colours(palette: Palette) = listOfNotNull(
        "sky" to palette.sky,
        "ground" to palette.ground,
        "text" to palette.fg,
        "muted" to palette.muted,
        "button" to palette.well,
        "edge" to palette.edge,
        "main" to palette.main,
        ("onMain" to palette.ink).takeIf { palette.ink != inkOn(palette.main) },
    )

    private fun isReadable(palette: Palette) = palette.run {
        listOf(sky, ground, well).all { contrast(fg, it) >= 4.5 } &&
            listOf(sky, ground).all { contrast(muted, it) >= 3 } &&
            contrast(ink, main) >= 3
    }

    /** A name on one line, or an empty text if there is none. */
    private fun name(json: JSONObject, key: String): String {
        val words = if (json.isNull(key)) "" else json.optString(key)
        return words.split(Regex("\\s+")).joinToString(" ").filterNot { it.isISOControl() }.trim().begin(LONGEST_NAME).trim()
    }

    /** Two sets with the same name could not be told apart. */
    private fun free(name: String, sets: List<ThemeSet>): String {
        var number = 1
        var free = name
        while (sets.any { it.name.equals(free, ignoreCase = true) }) free = "$name ${++number}"
        return free
    }

    /** The set that the file names, or else the first that suits. */
    private fun chosen(json: JSONObject, key: String, sets: List<ThemeSet>, light: Boolean): Int {
        val named = sets.indexOfFirst { it.name.equals(name(json, key), ignoreCase = true) }
        return if (named >= 0) named else sets.indexOfFirst { it.palette.light == light }.coerceAtLeast(0)
    }
}
