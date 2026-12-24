package me.ri3d.welle.ui

import android.view.View
import android.widget.ScrollView

/** Scrolls one [Board] that may be higher than the space for it. */
class Scroll(private val kit: Kit, private val content: Board, private val high: (width: Float) -> Float) : ScrollView(kit.context) {
    init {
        isVerticalScrollBarEnabled = false
        isFillViewport = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isFocusable = false
        addView(content)
    }

    override fun measureChildWithMargins(child: View, widthSpec: Int, widthUsed: Int, heightSpec: Int, heightUsed: Int) =
        measureChild(child, widthSpec, heightSpec)

    override fun measureChild(child: View, widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = maxOf(MeasureSpec.getSize(heightSpec), Math.round(kit.px(high(width / kit.k))))
        child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
    }

    /** Call this when the height of the content changed. */
    fun refresh() {
        content.rearrange()
        requestLayout()
    }
}
