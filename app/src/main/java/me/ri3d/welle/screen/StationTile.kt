package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight

/** One of the places for presets, with the station that is there. */
class StationTile(
    kit: Kit, private val p: Palette, private val fit: StationNameFit, private val place: Int,
    tap: (Int) -> Unit, hold: (Station) -> Unit, remove: (Int) -> Unit,
) : Board(kit) {
    var station: Station? = null
        private set

    private val face = add(Tap(kit)).apply {
        radius = 22f
        onTap { tap(place) }
        onHold { station?.let(hold) }
    }
    private val logo = face.add(Tile(kit, 17f, 29f))
    private val number = face.add(Label(kit, 25f, Weight.SEMIBOLD, 30f, align = Align.END, tabular = true)).also { it.text = (place + 1).toString() }
    private val note = face.add(Label(kit, 19f, Weight.MEDIUM, 20f, align = Align.END, maxLines = 3, least = 14f)).also { it.text = kit.text(R.string.stations_missing) }
    private val name = face.add(Label(kit, 25f, Weight.SEMIBOLD, 30f, maxLines = 2, bottom = true, least = 16f))
    private val cross = add(Key(kit)).apply {
        icon = Glyph.CROSS
        iconSize = 32f
        stroke = 2.2f
        radius = 18f
        onTap { remove(place) }
    }

    init {
        face.arranged { w, h ->
            val pad = if (w < 190) 13f else 18f
            logo.at(pad, 18f, 68f, 68f)
            number.at(w - pad - 64, 18f, 60f, 30f)
            val beside = w - 2 * pad - 80
            note.size = fit.size(note.text, beside, 19f, 14f)
            note.at(pad + 76, 48f, beside, 60f)
            name.size = fit.size(name.text, w - 2 * pad, if (name.text.length > 16) 23f else 25f, 16f)
            name.at(pad, h - 76, w - 2 * pad, 60f)
        }
    }

    /** [on]: it plays, or it was lifted while [ordering]. */
    fun show(station: Station?, on: Boolean, ordering: Boolean) {
        this.station = station
        val taken = station != null
        val missing = station?.missing == true && !ordering
        val words = station?.name ?: kit.text(R.string.stations_empty)
        face.fill = if (on) p.fg else p.stationPlate
        face.isSelected = on
        face.contentDescription = listOfNotNull(kit.text(R.string.radio_preset_taken, place + 1, words), note.text.takeIf { missing }).joinToString(". ")
        face.isClickable = ordering || taken
        face.isFocusable = face.isClickable
        // While the order is changed, a finger that rests on a tile is about to drag it.
        face.isLongClickable = taken && !ordering
        logo.station = station
        logo.visible(taken)
        number.color = if (on) p.ground else p.muted
        number.visible(!taken || !ordering)
        note.color = number.color
        note.visible(missing)
        name.text = words
        name.color = if (on) p.ground else if (taken) p.fg else p.muted
        // A knob on the cross that goes away stands on the tile again.
        if (cross.isFocused && !(taken && ordering)) face.requestFocus()
        cross.visible(taken && ordering)
        cross.ink = name.color
        cross.contentDescription = kit.text(R.string.stations_remove, words)
        face.rearrange()
    }

    /** Where a knob goes on this tile, or null if it leaves it. The cross lies on the face, so the knob would not find it by itself. */
    fun next(focused: View, direction: Int): View? = when {
        focused === face && direction == FOCUS_RIGHT && cross.visibility == VISIBLE -> cross
        focused === cross && direction == FOCUS_LEFT -> face
        else -> null
    }

    private fun View.visible(yes: Boolean) {
        visibility = if (yes) View.VISIBLE else View.GONE
    }

    override fun arrange(w: Float, h: Float) {
        face.at(0f, 0f, w, h)
        cross.at(w - 78, 6f, 72f, 72f)
    }
}
