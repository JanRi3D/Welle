package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.LogoNote
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight

/** A station with its logo, and in words how it stands with it. [small] leaves more of a narrow card to the name. */
internal class LogosCard(kit: Kit, small: Boolean, tap: (Station) -> Unit) : Tap(kit) {
    private val side = if (small) 60f else 74f
    private val space = if (small) 12f else 16f
    private val tile = add(Tile(kit, if (small) 15f else 18f, if (small) 23f else 28f))
    private val name = add(Label(kit, NAME, Weight.SEMIBOLD, color = P.fg, maxLines = if (small) 3 else 2, least = LEAST))
    private val note = add(Label(kit, 20f, Weight.MEDIUM, 26f, P.muted, least = 16f))
    private val notes = kit.texts(R.array.logos_notes)

    /** Never shown, only measured. */
    private val word = Label(kit, SMALLER, Weight.SEMIBOLD)

    var station: Station? = null
        private set

    init {
        fill = P.well
        radius = 22f
        onTap { station?.let(tap) }
    }

    fun show(station: Station, note: LogoNote, hasLogo: Boolean) {
        if (this.station != station) {
            this.station = station
            tile.station = station
            name.text = station.name
            rearrange()
        }
        tile.hollow = if (hasLogo) 0 else RIM
        this.note.text = notes[note.ordinal]
        contentDescription = station.name + ". " + this.note.text
    }

    override fun arrange(w: Float, h: Float) {
        val left = space + side + space
        val wide = w - left - space
        name.size = nameSize(wide)
        name.line = name.size * 1.2f
        val nameHigh = name.tall(wide)
        val top = (h - nameHigh - 26) / 2
        tile.at(space, (h - side) / 2, side, side)
        name.at(left, top, wide, nameHigh)
        note.at(left, top + nameHigh, wide, 26f)
    }

    /** A name that is too long is set a little smaller and may take more lines, but no word is broken for that if it can be helped. */
    private fun nameSize(wide: Float): Float {
        name.size = NAME
        if (name.wide() <= wide) return NAME
        word.text = name.text.split(' ', '-', '/').maxBy { it.length }
        word.size = SMALLER
        while (word.wide() > wide && word.size > LEAST) word.size--
        return word.size
    }

    private companion object {
        val P = Palette.SETTINGS
        val RIM = Palette.hex("#5F7F7A")
        const val NAME = 25f
        const val SMALLER = 23f
        const val LEAST = 18f
    }
}
