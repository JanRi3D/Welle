package me.ri3d.welle.ui

import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import me.ri3d.welle.look.Palette

/** A short message at the bottom of the screen that goes away by itself. */
class Note private constructor(kit: Kit, text: String) : Board(kit) {
    private val label = add(Label(kit, 26f, Weight.SEMIBOLD, 34f, Palette.SETTINGS.ground, Align.CENTER, maxLines = 2)).also { it.text = text }
    private val leave = Runnable { (parent as? ViewGroup)?.removeView(this) }

    init {
        fill = Palette.SETTINGS.fg
        radius = 24f
    }

    override fun arrange(w: Float, h: Float) = label.at(SIDE, 18f, w - 2 * SIDE, h - 36)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postDelayed(leave, STAY_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(leave)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val SIDE = 36f
        private const val STAY_MS = 4_000L

        fun show(cover: FrameLayout, kit: Kit, text: String) {
            for (i in cover.childCount - 1 downTo 0) if (cover.getChildAt(i) is Note) cover.removeViewAt(i)
            val note = Note(kit, text)
            val wide = minOf(note.label.wide() + 2 * SIDE + 2, 1000f, cover.width / kit.k - 40)
            val high = note.label.tall(wide - 2 * SIDE) + 36
            val place = FrameLayout.LayoutParams(Math.round(kit.px(wide)), Math.round(kit.px(high)), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            place.bottomMargin = Math.round(kit.px(28f))
            cover.addView(note, place)
        }
    }
}
