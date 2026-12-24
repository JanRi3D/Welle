package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight
import kotlin.math.floor

/** The question at which place among the presets a station is to be saved, with all places to choose from. */
class StationPlaces(private val host: Host, private val station: Station) {
    private val kit = host.kit
    private val library = host.app.library
    private val perPage = host.app.prefs.presetLayout.perPage
    private val count = StationPlaceGrid.count(host.app.prefs, library)
    private val fit = StationNameFit(kit)

    /** What was at the places when the question was asked. */
    val presets = library.presets
    private val own = library.slotOf(station.id)
    private val head = Head()

    /** On narrow screens the places need the space at the sides for the names. */
    val sheet = Sheet(kit, 1640f, PAD_TOP, if (host.width / kit.k < 1500) 28f else 42f, PAD_BOTTOM)

    init {
        val cells = Board(kit)
        repeat(count) { cells.add(Cell(it)) }
        cells.arranged { w, _ ->
            val grid = grid(w)
            val high = high(w)
            for (i in 0 until count) getChildAt(i).at(grid.x(i), grid.y(i, high), grid.wide, high)
        }
        sheet.part(head, high = head::high)
        sheet.part(Scroll(kit, cells, ::tall), UNDER_HEAD) { minOf(room(it), tall(it)) }
    }

    private fun grid(width: Float) = StationPlaceGrid(perPage, count, width)

    /** The height that is left for the places. */
    private fun room(width: Float) = host.height / kit.k - 2 * MARGIN - PAD_TOP - head.high(width) - UNDER_HEAD - PAD_BOTTOM

    /** The height of a place. Many places are a little lower. If they still do not fit, half a row shows that they go on below. */
    private fun high(width: Float): Float {
        val room = room(width) - BELOW + StationPlaceGrid.GAP
        val rows = grid(width).rows
        val fitting = room / (LOW + StationPlaceGrid.GAP)
        return minOf(HIGH, room / (if (rows <= fitting) rows.toFloat() else floor(fitting - .5f) + .5f) - StationPlaceGrid.GAP)
    }

    /** The height of all places. */
    private fun tall(width: Float) = grid(width).tall(high(width)) + BELOW

    private fun choose(action: () -> Unit) {
        host.hideSheet()
        action()
    }

    /** What the question is about, with its buttons on the right. */
    private inner class Head : Board(kit) {
        private val title = add(Label(kit, 36f, Weight.SEMIBOLD, 46f, P.fg, maxLines = 2, middle = true, least = 28f))

        /** From right to left. A knob starts at the first one, which should not take the preset away. */
        private val keys = ArrayList<Key>()

        init {
            title.text = if (own < 0) kit.text(R.string.stations_save_to, station.name) else kit.text(R.string.stations_move, station.name, own + 1)
            keys += key(R.string.app_cancel, P.ground, P.edge, P.fg, host::hideSheet)
            if (own >= 0) keys += key(R.string.app_remove, P.sky, Palette.DANGER_EDGE, Palette.DANGER_TEXT) { choose { library.clearSlot(own) } }
        }

        private fun key(name: Int, fill: Int, border: Int, color: Int, tap: () -> Unit) = add(Key(kit)).apply {
            plate(fill, border, 20f)
            ink = color
            text = kit.text(name)
            textSize = 26f
            onTap(tap)
        }

        private fun wide(key: Key) = key.wide() + 84

        fun high(width: Float) = maxOf(KEY, title.tall(width - keys.sumOf { wide(it) + StationPlaceGrid.GAP.toDouble() }.toFloat()))

        override fun arrange(w: Float, h: Float) {
            var right = w
            for (key in keys) {
                key.at(right - wide(key), (h - KEY) / 2, wide(key), KEY)
                right -= wide(key) + StationPlaceGrid.GAP
            }
            title.at(0f, 0f, right, h)
        }
    }

    /** One of the places: its number, and what is there now. */
    private inner class Cell(place: Int) : Tap(kit) {
        private val number = add(Label(kit, 22f, Weight.MEDIUM, 28f))
        private val name = add(Label(kit, 24f, Weight.SEMIBOLD, 29f, maxLines = 3, middle = true))

        init {
            val there = library[presets[place]]
            val ink = if (place == own) P.ground else if (there != null) P.fg else P.muted
            plate(if (place == own) P.fg else P.ground, if (place == own) P.fg else P.edge, 20f)
            isSelected = place == own
            number.text = (place + 1).toString()
            number.color = ink and 0xFFFFFF or (219 shl 24) // 86 %
            name.text = there?.name ?: kit.text(R.string.stations_empty)
            name.color = ink
            contentDescription = kit.text(R.string.radio_preset_taken, place + 1, name.text)
            onTap { choose { library.setPreset(place, station.id) } }
        }

        override fun arrange(w: Float, h: Float) {
            val pad = if (w < 190) 13f else 20f
            val room = w - 2 * pad
            // Two lines of a name also have to fit into a low place.
            val low = h < 100
            val most = if (low) 22f else 24f
            number.line = if (low) 25f else 28f
            name.size = fit.size(name.text, room, most, LEAST)
            // Only a name that is too long for two small lines gets a third one.
            while (name.size > LEAST && name.linesFor(room) > 2) name.size--
            name.line = (if (low) 25f else 29f) * name.size / most
            val nameHigh = name.tall(room)
            val top = (h - number.line - nameHigh) / 2
            number.at(pad, top, room, number.line)
            name.at(pad, top + number.line, room, nameHigh)
        }
    }

    private companion object {
        val P = Palette.SETTINGS
        const val MARGIN = 20f
        const val PAD_TOP = 32f
        const val PAD_BOTTOM = 39f

        /** The space under the last row. Without it, rounding to pixels could cut the edge of the places there. */
        const val BELOW = 3f
        const val UNDER_HEAD = 22f
        const val KEY = 88f
        const val LOW = 88f
        const val HIGH = 118f

        /** The smallest letters of a name. */
        const val LEAST = 15f
    }
}
