package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Weight

/** The logo with the name of the app, a little above the middle and as large as there is room for. */
internal class AboutPageLogo(kit: Kit) : Board(kit) {
    private val mark = add(Mark(kit))
    private val name = add(Label(kit, NAME, Weight.SEMIBOLD, color = Palette.SETTINGS.fg, spacing = -.01f))
    private val purpose = add(Label(kit, PURPOSE, Weight.MEDIUM, color = Palette.SETTINGS.muted))
    private val textWide: Float

    init {
        name.text = kit.text(R.string.app_name)
        purpose.text = kit.text(R.string.about_purpose)
        textWide = maxOf(name.wide(), purpose.wide()) + 2
    }

    override fun arrange(w: Float, h: Float) {
        val part = minOf(1f, w / (MARK + GAP + textWide))
        val left = (w - (MARK + GAP + textWide) * part) / 2
        val middle = (h - 60) / 2
        mark.at(left, middle - MARK / 2 * part, MARK * part, MARK * part)
        name.size = NAME * part
        name.line = NAME * 1.05f * part
        purpose.size = PURPOSE * part
        purpose.line = 40 * part
        val top = middle - (name.line + purpose.line) / 2
        val x = left + (MARK + GAP) * part
        name.at(x, top, w - x, name.line)
        purpose.at(x, top + name.line, w - x, purpose.line)
    }

    /** The bars of the logo, on a field of 100 × 100. */
    private class Mark(kit: Kit) : View(kit.context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()

        override fun onDraw(canvas: Canvas) {
            paint.color = Palette.SETTINGS.fg
            for (i in LEFT.indices) bar(canvas, LEFT[i], TOP[i], 72f, 7f)
            paint.color = NEEDLE
            bar(canvas, 64f, 16f, 84f, 10f)
        }

        /** With round ends that reach beyond [top] and [bottom]. */
        private fun bar(canvas: Canvas, x: Float, top: Float, bottom: Float, wide: Float) {
            val unit = width / 100f
            val r = wide / 2
            box.set((x - r) * unit, (top - r) * unit, (x + r) * unit, (bottom + r) * unit)
            canvas.drawRoundRect(box, r * unit, r * unit, paint)
        }

        private companion object {
            val LEFT = floatArrayOf(8f, 22f, 36f, 50f, 78f, 92f)
            val TOP = floatArrayOf(36f, 50f, 50f, 36f, 50f, 36f)
            val NEEDLE = Palette.hex("#FF8F45")
        }
    }

    private companion object {
        const val MARK = 168f
        const val GAP = 44f
        const val NAME = 92f
        const val PURPOSE = 30f
    }
}
