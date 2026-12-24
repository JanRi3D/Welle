package me.ri3d.welle.screen

import android.graphics.Rect
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Group
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** The groups on the left of the station screen, and above them the way back to the radio. */
class StationRail(kit: Kit, private val p: Palette, roomy: Boolean, back: () -> Unit, private val pick: (Group) -> Unit) : Board(kit) {
    /** One of the groups, and how much is in it. */
    class Entry(val group: Group, val name: String, val note: String, val count: Int)

    /** The space left of the plates, and in them. */
    private val left = if (roomy) 24f else 14f
    private val pad = if (roomy) 20f else 18f

    private val title = add(Key(kit)).apply {
        icon = Glyph.ARROW_BACK
        stroke = 1.8f
        text = kit.text(R.string.radio_stations)
        textSize = 36f
        gap = 16f
        start = pad
        ink = p.fg
        radius = 22f
        onTap(back)
    }
    private val lines = ArrayList<Line>()

    /** Five lines fill the rail. If there are more, they are a little lower, so that one can see that they go on below. */
    private val high get() = if (lines.size > 5) 106f else HIGH
    private val list = Board(kit).apply {
        arranged { w, _ -> lines.forEachIndexed { i, line -> line.at(0f, i * high, w, high) } }
    }
    private val scroll = add(Scroll(kit, list) { lines.size * high })

    init {
        fill = p.ground
    }

    /** [open] is the group whose stations show, or null while they are from all groups. */
    fun show(entries: List<Entry>, open: Group?) {
        if (lines.size != entries.size) {
            while (lines.size > entries.size) list.removeView(lines.removeAt(lines.lastIndex))
            while (lines.size < entries.size) lines += list.add(Line())
            scroll.refresh()
        }
        lines.zip(entries) { line, entry -> line.show(entry, entry.group.isSame(open)) }
    }

    /** The open group gets the focus, so that a knob can go on from one group to the next. */
    fun focus() {
        (lines.find { it.isSelected } ?: title).requestFocus()
    }

    /** Scrolls to the open group and half a line more on each side, once there is something to scroll. */
    fun reveal() {
        post { lines.find { it.isSelected }?.run { requestRectangleOnScreen(Rect(0, -height / 2, width, height * 3 / 2), true) } }
    }

    override fun arrange(w: Float, h: Float) {
        title.at(left, TOP, w - left, HIGH)
        scroll.at(left, TOP + HIGH + 6, w - left, h - TOP - HIGH - 6)
    }

    private inner class Line : Tap(kit) {
        private val name = add(Label(kit, 29f, Weight.MEDIUM, 36f, p.muted, least = 21f))
        private val openName = add(Label(kit, 29f, Weight.SEMIBOLD, 36f, p.fg, least = 21f))
        private val note = add(Label(kit, 21f, Weight.MEDIUM, 27f, p.muted, least = 17f))
        private val count = add(Label(kit, 27f, Weight.SEMIBOLD, 63f, align = Align.END, tabular = true))
        private var group: Group? = null

        init {
            radius = 22f
            openRight = true
            onTap { group?.let(pick) }
        }

        fun show(entry: Entry, open: Boolean) {
            group = entry.group
            name.text = entry.name
            openName.text = entry.name
            name.visibility = if (open) View.GONE else View.VISIBLE
            openName.visibility = if (open) View.VISIBLE else View.GONE
            note.text = entry.note
            count.text = entry.count.toString()
            count.color = if (open) p.fg else p.muted
            fill = if (open) p.sky else 0
            isSelected = open
            contentDescription = entry.name
            rearrange()
        }

        override fun arrange(w: Float, h: Float) {
            val end = w - 24
            val countWide = count.wide() + 2
            val textWide = end - countWide - 14 - pad
            val top = (h - 63) / 2
            name.at(pad, top, textWide, 36f)
            openName.at(pad, top, textWide, 36f)
            note.at(pad, top + 36, textWide, 27f)
            count.at(end - countWide, top, countWide, 63f)
        }
    }

    private companion object {
        const val TOP = 14f
        const val HIGH = 114f
    }
}
