package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewTreeObserver
import android.widget.AbsListView
import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.GlyphPen
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight
import kotlin.math.floor

/** The plate of a station: like the buttons on a light sky, like the ground on a dark one. */
val Palette.stationPlate get() = if (light) well else ground

/** Finds the size for the name of a station that has two lines: as large as possible, but no word is broken. */
class StationNameFit(kit: Kit) {
    private val paint = Paint().apply {
        typeface = kit.font(Weight.SEMIBOLD)
        textSize = 100f
    }

    fun size(name: String, room: Float, most: Float, least: Float): Float {
        val whole = paint.measureText(name)
        // A name that is only a little too long for one line gets a little smaller rather than a second line.
        val part = if (whole * most <= room * 110) whole else name.split(' ', '-', '/').maxOf { paint.measureText(it) }
        return if (part * most <= room * 100) most else maxOf(least, floor(room * 100 / part))
    }
}

/** Shows other items. A knob stays at its place in the list, even if what was there is gone. */
fun <T> Grid<T, *>.change(items: List<T>) {
    val at = focusedChild?.let(::getPositionForView) ?: -1
    this.items = items
    if (at >= 0) post { getChildAt(minOf(at, items.lastIndex) - firstVisiblePosition)?.requestFocus() }
}

/**
 * Goes to the row of an item. A grid whose items have just changed first returns to where it was, whatever
 * it was told. So it is told again when it has done that, before anything is drawn.
 */
fun Grid<*, *>.goTo(position: Int) {
    setSelection(position)
    if (childCount == 0) return
    val tree = viewTreeObserver
    tree.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            tree.removeOnPreDrawListener(this)
            setSelection(position)
            return false
        }
    })
}

/** The stations of a group in columns, as many as there is room for. [bind] puts a station on a card. */
class StationList(
    kit: Kit, p: Palette, width: Float, make: () -> StationCard,
    private val bind: (StationCard, Station) -> Unit, private val scrolled: () -> Unit,
) : Board(kit), StationPage {
    private val hint = Label(kit, 24f, Weight.REGULAR, 32f, p.muted, maxLines = 2).also { it.text = kit.text(R.string.stations_star_hint) }
    private val hintHigh = hint.tall(width)
    private val sentence = Label(kit, 32f, Weight.MEDIUM, 42f, p.fg, maxLines = 3)
    private val grid = add(Grid(kit, maxOf(1, ((width + GAP) / (LEAST + GAP)).toInt()), GAP, HIGH, make, bind)).apply {
        // The hint stands under the last station, so the list has to end above it.
        setPadding(0, 0, 0, Math.round(kit.px(ABOVE_HINT + hintHigh + BELOW_HINT)))
        clipToPadding = false
    }
    private var hinted = true

    override val view get() = this
    override var first: Int
        get() = grid.firstVisiblePosition
        set(value) = grid.goTo(value)

    init {
        add(sentence)
        add(hint)
        // This is told at once where the list stands, so everything has to be there by now.
        grid.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(list: AbsListView, state: Int) {
                if (state == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) scrolled()
            }

            override fun onScroll(list: AbsListView, first: Int, visible: Int, total: Int) = placeHint()
        })
    }

    /** Without [stations] it says [nothing]. [hinted]: explains the stars. */
    fun show(stations: List<Station>, nothing: String, hinted: Boolean) {
        this.hinted = hinted
        sentence.text = if (stations.isEmpty()) nothing else ""
        if (stations == grid.items) {
            // Only the cards that can be seen, and in their place: a knob that stands on one of them stays there.
            for (i in 0 until grid.childCount) grid.items.getOrNull(grid.firstVisiblePosition + i)?.let { bind(grid.getChildAt(i) as StationCard, it) }
        } else {
            grid.change(stations)
        }
        rearrange()
    }

    /** Under the last station, wherever that is right now. */
    private fun placeHint() {
        val last = grid.getChildAt(grid.childCount - 1)
        val above = when {
            grid.items.isEmpty() -> kit.px(20 + sentence.tall(w) + 4)
            last != null && grid.lastVisiblePosition == grid.items.lastIndex -> last.bottom + kit.px(ABOVE_HINT)
            else -> height.toFloat()
        }
        hint.translationY = above
        hint.visibility = if (hinted) View.VISIBLE else View.INVISIBLE
    }

    override fun arrange(w: Float, h: Float) {
        grid.at(0f, 0f, w, h)
        sentence.at(0f, 20f, w, sentence.tall(w))
        hint.at(0f, 0f, w, hintHigh)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        placeHint()
    }

    private companion object {
        const val GAP = 12f
        const val HIGH = 114f

        /** The width a card needs at least. */
        const val LEAST = 380f
        const val ABOVE_HINT = 24f
        const val BELOW_HINT = 28f
    }
}

/** A station in the list: a tap plays it, holding it asks for its place. The star saves it at the first free one, or asks. */
class StationCard(
    kit: Kit, private val p: Palette, private val fit: StationNameFit,
    play: (Station) -> Unit, save: (Station) -> Unit, ask: (Station) -> Unit,
) : Board(kit) {
    private val face = add(Face())
    private val star = add(Key(kit)).apply {
        icon = Glyph.STAR
        stroke = 2f
        textSize = 28f
        gap = 8f
        radius = 22f
    }
    private var station: Station? = null

    init {
        radius = 22f
        face.onTap { station?.let(play) }
        face.onHold { station?.let(ask) }
        star.onTap { station?.let(save) }
    }

    /** [slot] is the place among the presets, or -1. */
    fun show(station: Station, slot: Int, playing: Boolean, note: String) {
        this.station = station
        fill = if (playing) p.fg else p.stationPlate
        face.show(station, note, if (playing) p.ground else p.fg, if (playing) p.ground else p.muted)
        face.isSelected = playing
        star.ink = if (playing) p.ground else p.muted
        star.solid = slot >= 0
        star.text = if (slot >= 0) (slot + 1).toString() else ""
        star.contentDescription = if (slot >= 0) kit.text(R.string.radio_is_preset, station.name, slot + 1) else kit.text(R.string.stations_save_star, station.name)
    }

    override fun arrange(w: Float, h: Float) {
        // Narrow cards need the space for the name.
        val starWide = if (w < 460) 98f else 114f
        face.at(0f, 0f, w - starWide, h)
        star.at(w - starWide, 0f, starWide, h)
    }

    /** All of the card but the star. */
    private inner class Face : Tap(kit) {
        private val tile = add(Tile(kit, 19f, 30f), 16f, 20f, 74f, 74f)
        private val name = add(Label(kit, 29f, Weight.SEMIBOLD, 34f, maxLines = 2, middle = true, least = 16f))
        private val note = add(Label(kit, 21f, Weight.MEDIUM, 27f, least = 17f))
        private val pen = GlyphPen(kit)
        private var web = false
        private var globeX = 0f
        private var globeY = 0f

        init {
            radius = 22f
            openRight = true
        }

        fun show(station: Station, words: String, ink: Int, soft: Int) {
            tile.station = station
            web = station.isWeb
            name.text = station.name
            name.color = ink
            note.text = words
            note.color = soft
            contentDescription = listOfNotNull(station.name, kit.text(R.string.radio_web).takeIf { web }, words.takeIf { station.missing }).joinToString(". ")
            rearrange()
        }

        override fun arrange(w: Float, h: Float) {
            val room = w - 108
            val nameRoom = room - if (web) GLOBE + 12 else 0f
            name.size = fit.size(name.text, nameRoom, 29f, 16f)
            val lines = name.linesFor(nameRoom)
            val noteHigh = if (note.text.isEmpty()) 0f else 27f
            val top = (h - lines * 34 - noteHigh) / 2
            name.at(108f, top, nameRoom, lines * 34f)
            note.at(108f, top + lines * 34, room, noteHigh)
            globeX = 108 + 12 + if (lines == 1) minOf(nameRoom, name.wide()) else nameRoom
            globeY = top + (lines * 34 - GLOBE) / 2
        }

        override fun drawContent(canvas: Canvas) {
            if (web) pen.draw(canvas, Glyph.GLOBE, kit.px(globeX), kit.px(globeY), GLOBE, note.color)
        }
    }

    private companion object {
        /** The mark of web radio behind the name. */
        const val GLOBE = 25f
    }
}
