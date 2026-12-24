package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** One of the places where the presets can be: a small drawing of the radio screen, and its name. */
internal class LayoutPageCard(kit: Kit, val layout: PresetLayout, name: String) : Tap(kit) {
    /** A rectangle in the drawing. All have the same colour, [opacity] tells them apart. */
    private class Piece(val x: Float, val y: Float, val w: Float, val h: Float, val radius: Float, val opacity: Float = 1f)

    private val pieces = pieces().toTypedArray()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val label = add(Label(kit, 22f, Weight.SEMIBOLD, LINE, align = Align.CENTER, least = 18f))

    var chosen = false
        set(value) {
            field = value
            paint()
        }

    init {
        label.text = name
        contentDescription = name
        paint()
    }

    private fun paint() {
        val p = Palette.SETTINGS
        plate(if (chosen) p.fg else p.ground, if (chosen) p.fg else p.edge, 20f)
        label.color = if (chosen) p.ground else p.fg
        isSelected = chosen
    }

    private fun pieces() = ArrayList<Piece>().apply {
        val below = layout == PresetLayout.FOUR || layout == PresetLayout.SIX || layout == PresetLayout.EIGHT
        // The station with its name and its text
        add(Piece(4f, 4f, 122f, if (below) 50f else 66f, 3f, .28f))
        add(Piece(12f, 14f, 58f, 11f, 3f))
        add(Piece(12f, if (below) 38f else 54f, 106f, 9f, 2f, .7f))
        when (layout) {
            PresetLayout.SIDE -> repeat(layout.perPage) { add(Piece(134f + it % 3 * 18, 4 + it / 3 * 17.4f, 14f, 13.4f, 3f)) }
            PresetLayout.NONE -> {
                add(Piece(134f, 4f, 54f, 42f, 3f, .6f))
                add(Piece(134f, 50f, 54f, 20f, 3f, .6f))
            }
            else -> {
                add(Piece(134f, 4f, 54f, 50f, 3f, .6f))
                val step = 188f / layout.perPage
                repeat(layout.perPage) { add(Piece(4 + it * step, 60f, step - 4, 10f, 2f)) }
            }
        }
    }

    /** The drawing gets smaller where the cards are narrow. */
    private fun scale(w: Float) = minOf(1f, (w - 32) / WIDE)
    private fun top(w: Float, h: Float) = (h - HIGH * scale(w) - 12 - LINE) / 2

    override fun arrange(w: Float, h: Float) = label.at(10f, h - top(w, h) - LINE, w - 20, LINE)

    override fun drawContent(canvas: Canvas) {
        val scale = kit.px(scale(w))
        val left = (width - WIDE * scale) / 2
        val top = kit.px(top(w, h))
        paint.color = label.color
        for (piece in pieces) {
            paint.alpha = Math.round(255 * piece.opacity)
            box.set(piece.x, piece.y, piece.x + piece.w, piece.y + piece.h)
            box.set(left + box.left * scale, top + box.top * scale, left + box.right * scale, top + box.bottom * scale)
            canvas.drawRoundRect(box, piece.radius * scale, piece.radius * scale, paint)
        }
    }

    private companion object {
        const val WIDE = 192f
        const val HIGH = 74f
        const val LINE = 26.4f
    }
}
