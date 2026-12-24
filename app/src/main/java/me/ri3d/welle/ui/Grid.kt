package me.ri3d.welle.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView

/**
 * A long list in columns. Only the rows on the screen have views, so it stays quick with hundreds of
 * stations. [make] builds a cell, [fill] puts an item in it.
 */
class Grid<T, V : View>(
    private val kit: Kit,
    columns: Int,
    gap: Float,
    private val rowHeight: Float,
    private val make: () -> V,
    private val fill: (V, T) -> Unit,
) : GridView(kit.context) {
    private val source = Source()

    var items: List<T> = emptyList()
        set(value) {
            field = value
            source.notifyDataSetChanged()
        }

    init {
        numColumns = columns
        horizontalSpacing = Math.round(kit.px(gap))
        verticalSpacing = Math.round(kit.px(gap))
        stretchMode = STRETCH_COLUMN_WIDTH
        selector = ColorDrawable(Color.TRANSPARENT)
        cacheColorHint = 0
        isVerticalScrollBarEnabled = false
        // The cells take taps and the focus themselves.
        itemsCanFocusCompat()
        adapter = source
    }

    private fun itemsCanFocusCompat() {
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        isFocusable = false
    }

    /** Fills the visible cells again, when the items stayed but what they show changed. */
    fun refresh() = source.notifyDataSetChanged()

    /** A knob goes from cell to cell, and only cells on the screen exist. So the list scrolls until half of the next row can be seen, too. */
    override fun requestChildFocus(child: View, focused: View) {
        super.requestChildFocus(child, focused)
        if (rootView.isInTouchMode) return
        val ahead = Math.round(kit.px(rowHeight / 2))
        val below = child.bottom + ahead - height + paddingBottom
        val above = child.top - ahead - paddingTop
        if (below > 0) smoothScrollBy(below, SCROLL_MS) else if (above < 0) smoothScrollBy(above, SCROLL_MS)
    }

    /** The cells have the focus. With keys a GridView also has a selection of its own, and it would jump back there at every layout. */
    override fun isInTouchMode() = true

    /** A knob that is faster than the list waits for the next row instead of leaving the list. */
    override fun focusSearch(focused: View, direction: Int): View? {
        val next = super.focusSearch(focused, direction)
        val isMore = when (direction) {
            FOCUS_UP, FOCUS_BACKWARD -> firstVisiblePosition > 0
            FOCUS_DOWN, FOCUS_FORWARD -> lastVisiblePosition < count - 1
            else -> false
        }
        return if (isMore && (next == null || !holds(next))) focused else next
    }

    private fun holds(view: View) = generateSequence(view.parent) { it.parent }.any { it === this }

    private companion object {
        const val SCROLL_MS = 150
    }

    private inner class Source : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int): Any? = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            @Suppress("UNCHECKED_CAST")
            val cell = old as V? ?: make().apply {
                layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(kit.px(rowHeight)))
            }
            fill(cell, items[position])
            return cell
        }
    }
}
