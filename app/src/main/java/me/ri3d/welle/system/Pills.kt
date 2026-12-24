package me.ri3d.welle.system

import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.strongKey

private val P = Palette.SETTINGS

/** A pill over another app. Its content decides how [wide] it is; both sizes are in units of the design. */
internal abstract class Pill(kit: Kit, val high: Float, radius: Float) : Board(kit) {
    var wide = 0f
        protected set

    init {
        fill = P.ground
        border = P.edge
        this.radius = radius
    }

    /** A little more than the letters need, because positions are rounded to whole pixels. */
    protected fun Label.room() = wide() + 1
}

/** The station and what it says. */
internal class TextPill(kit: Kit) : Pill(kit, high = 100f, radius = 28f) {
    private val tile = add(Tile(kit, 17f, 30f), 18f, 16f, 68f, 68f)
    private val name = add(Label(kit, 32f, Weight.SEMIBOLD, color = P.fg, middle = true))
    private val text = add(Label(kit, 29f, color = P.muted, middle = true))

    private var shown: Triple<Station, String, Float>? = null

    /** Fits both into [most] units. False if they are there already. */
    fun show(station: Station, line: String, most: Float): Boolean {
        val new = Triple(station, line, most)
        if (new == shown) return false
        shown = new
        tile.station = station
        name.text = station.name
        text.text = line
        val between = if (line.isEmpty()) 0f else 24f
        val room = most - NAME_X - between - END
        val nameWide = minOf(name.room(), if (line.isEmpty()) room else room * .6f)
        val textWide = if (line.isEmpty()) 0f else minOf(text.room(), room - nameWide)
        name.at(NAME_X, 0f, nameWide, high)
        text.at(NAME_X + nameWide + between, 0f, textWide, high)
        wide = NAME_X + nameWide + between + textWide + END
        return true
    }

    private companion object {
        const val NAME_X = 110f
        const val END = 42f
    }
}

/** Traffic news from a station, with a button to go back to the programme. */
internal class NewsPill(kit: Kit, station: Station, most: Float, skip: () -> Unit) : Pill(kit, high = 136f, radius = 32f) {
    init {
        add(Tile(kit, 22f, 40f), 24f, 24f, 88f, 88f).station = station
        val title = add(Label(kit, 38f, Weight.SEMIBOLD, line = 46f, color = P.fg, least = 28f)).apply { text = kit.text(R.string.system_traffic) }
        val from = add(Label(kit, 27f, line = 34f, color = P.muted, least = 22f)).apply { text = kit.text(R.string.system_traffic_from, station.name) }
        val key = add(kit.strongKey(P, 24f, skip)).apply {
            text = kit.text(R.string.system_skip)
            textSize = 34f
        }
        val text = maxOf(title.room(), from.room())
        // On a phone held upright the space around the texts shrinks first, and then the texts.
        val lack = maxOf(0f, TEXT_X + text + 66 + key.wide() + 120 + 11 - most)
        val between = 66 - minOf(lack * .4f, 40f)
        val keyWide = key.wide() + 120 - minOf(lack * .6f, 60f)
        val textWide = minOf(text, most - TEXT_X - between - keyWide - 11)
        title.at(TEXT_X, 28f, textWide, 46f)
        from.at(TEXT_X, 74f, textWide, 34f)
        key.at(TEXT_X + textWide + between, 11f, keyWide, 114f)
        wide = TEXT_X + textWide + between + keyWide + 11
    }

    private companion object {
        const val TEXT_X = 138f
    }
}
