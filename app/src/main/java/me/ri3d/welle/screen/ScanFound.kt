package me.ri3d.welle.screen

import android.view.ViewGroup
import android.widget.AbsListView
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight

/** The list of the stations a scan has found. */
class ScanFound(kit: Kit, palette: Palette, style: FoundStyle) {
    val view = Grid(kit, style.columns, style.gap, style.high, { FoundCard(kit, palette, style) }, FoundCard::show)

    /** The listener has not scrolled away from the end of the list. */
    private var atEnd = true

    init {
        view.verticalSpacing = Math.round(kit.px(style.rowGap))
        view.setPadding(0, 0, 0, Math.round(kit.px(style.foot)))
        view.clipToPadding = false
        view.setOnScrollListener(object : AbsListView.OnScrollListener {
            /** How long the list was when the finger began to move. More stations may come before it is lifted. */
            private var count = 0

            override fun onScroll(list: AbsListView, first: Int, visible: Int, total: Int) = Unit

            override fun onScrollStateChanged(list: AbsListView, state: Int) = when (state) {
                AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL -> {
                    atEnd = false
                    count = list.count
                }
                AbsListView.OnScrollListener.SCROLL_STATE_IDLE -> atEnd = list.lastVisiblePosition >= count - 1
                else -> Unit
            }
        })
    }

    /** While the list is [growing] the latest station stays in sight, unless the listener looks at others. */
    fun show(stations: List<Station>, growing: Boolean) {
        // A knob can go through the list when it rests. A list that grows would move away under it.
        view.descendantFocusability = if (growing) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (stations == view.items) return
        // Fewer than before: another scan began.
        if (stations.size < view.items.size) atEnd = true
        view.items = stations
        if (growing && atEnd) view.goTo(stations.lastIndex)
    }
}

/** A station in the list: its logo and its name. A tap does nothing, but a knob can stand on it. */
class FoundCard(kit: Kit, palette: Palette, private val style: FoundStyle) : Tap(kit) {
    private val tile = add(Tile(kit, style.tileRadius, style.letters))
    private val name = add(Label(kit, style.name, Weight.SEMIBOLD, color = palette.fg, maxLines = 2, middle = true, least = style.name * .74f))

    init {
        fill = palette.well
        radius = style.radius
        isClickable = false
    }

    fun show(station: Station) {
        tile.station = station
        name.size = if (station.name.length > LONG) style.name * .87f else style.name
        name.text = station.name
    }

    override fun arrange(w: Float, h: Float) {
        val x = style.pad + style.tile + style.tileGap
        tile.at(style.pad, (h - style.tile) / 2, style.tile, style.tile)
        name.at(x, 0f, w - x - style.pad, h)
    }

    private companion object {
        /** Names with more letters are set a little smaller. */
        const val LONG = 15
    }
}
