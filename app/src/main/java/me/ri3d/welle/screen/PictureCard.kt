package me.ri3d.welle.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.BackdropPen
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.GlyphPen
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A card to choose what is seen behind the pictures of the station: how it looks, and its name. */
class PictureCard(kit: Kit, val backdrop: Backdrop, title: String) : Tap(kit) {
    private val still = add(BackdropStill(kit, backdrop))
    private val name = add(Label(kit, 24f, Weight.SEMIBOLD, LINE, align = Align.CENTER, least = 17f)).also { it.text = title }

    var chosen = false
        set(value) {
            field = value
            isSelected = value
            fill = if (value) P.fg else P.ground
            border = if (value) P.fg else P.edge
            still.ink = if (value) P.ground else P.fg
            name.color = still.ink
        }

    /** The listener's own picture. */
    var photo by still::photo

    init {
        radius = 20f
        chosen = false
        contentDescription = title
    }

    override fun arrange(w: Float, h: Float) {
        val wide = minOf(BackdropStill.WIDE, w - 2 * SIDE)
        val high = wide * BackdropStill.HIGH / BackdropStill.WIDE
        val top = (h - high - GAP - LINE) / 2
        still.at((w - wide) / 2, top, wide, high)
        name.at(SIDE, top + high + GAP, w - 2 * SIDE, LINE)
    }

    companion object {
        /** The height a card needs. */
        const val LEAST = 142f

        private val P = Palette.SETTINGS
        private const val SIDE = 6f
        private const val GAP = 14f
        private const val LINE = 29f
    }
}

/** What a backdrop looks like while it stands still, drawn on a field of 136 × 76. */
private class BackdropStill(private val kit: Kit, private val backdrop: Backdrop) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pen = GlyphPen(kit)
    private val box = RectF()

    /** The pixels of one unit of the field. */
    private var unit = 0f
    private val lines = Path()

    var ink = 0
        set(value) {
            field = value
            invalidate()
        }

    var photo: Bitmap? = null
        set(value) {
            field = value
            fitPhoto()
            invalidate()
        }

    private fun fitPhoto() {
        paint.shader = photo?.takeIf { width > 0 && height > 0 }?.let { Tile.cover(it, width, height) }
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        unit = w / WIDE
        fitPhoto()
        lines.rewind()
        when (backdrop) {
            Backdrop.NONE -> {
                line(48f, 58f, 88f, 18f)
                lines.addCircle(68 * unit, 38 * unit, 27 * unit, Path.Direction.CW)
            }
            Backdrop.CIRCLE -> for (i in 0 until 2 * BARS.size) {
                val angle = PI * i / BARS.size
                val end = 17 + .32f * BARS[i % BARS.size]
                val x = cos(angle).toFloat()
                val y = sin(angle).toFloat()
                line(68 + 13 * x, 38 + 13 * y, 68 + end * x, 38 + end * y)
            }
            Backdrop.WAVES -> WAVE.forEachIndexed { i, y ->
                if (i == 0) lines.moveTo(4 * unit, y * unit) else lines.lineTo((4 + 4 * i) * unit, y * unit)
            }
            else -> Unit
        }
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
        lines.moveTo(x1 * unit, y1 * unit)
        lines.lineTo(x2 * unit, y2 * unit)
    }

    override fun onDraw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = ink
        when (backdrop) {
            Backdrop.NONE, Backdrop.CIRCLE, Backdrop.WAVES -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4 * unit
                canvas.drawPath(lines, paint)
            }
            Backdrop.BARS, Backdrop.RAINBOW -> BARS.forEachIndexed { i, high ->
                if (backdrop == Backdrop.RAINBOW) paint.color = BackdropPen.RAINBOW[i]
                box.set((4 + 11 * i) * unit, (72 - high) * unit, (11 + 11 * i) * unit, 72 * unit)
                canvas.drawRoundRect(box, 3 * unit, 3 * unit, paint)
            }
            Backdrop.EQUALISER -> BARS.forEachIndexed { i, high -> bricks(canvas, 4 + 11 * i, 8, high / 7, 72, 5) }
            Backdrop.RETRO -> RETRO.forEachIndexed { i, rows -> bricks(canvas, 6 + 16 * i, 13, rows, 71, 9) }
            Backdrop.OWN -> drawOwn(canvas)
        }
    }

    /** One above the other from [bottom] up, with two units between them. In the retro display the loud ones are red. */
    private fun bricks(canvas: Canvas, x: Int, wide: Int, rows: Int, bottom: Int, high: Int) {
        for (row in 0 until rows) {
            if (backdrop == Backdrop.RETRO) paint.color = if (row < 4) ink else BackdropPen.RAINBOW[0]
            val y = bottom - row * (high + 2)
            canvas.drawRect(x * unit, (y - high) * unit, (x + wide) * unit, y * unit, paint)
        }
    }

    private fun drawOwn(canvas: Canvas) {
        if (paint.shader == null) return pen.draw(canvas, Glyph.PICTURE, (width - height) / 2f, 0f, height / kit.k, ink, 1.3f)
        paint.color = -1
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, 10 * unit, 10 * unit, paint)
    }

    companion object {
        const val WIDE = 136f
        const val HIGH = 76f

        /** One moment of sound. The equaliser and the circle show the same as the bars. */
        private val BARS = intArrayOf(18, 34, 46, 28, 52, 38, 60, 44, 26, 50, 36, 20)
        private val RETRO = intArrayOf(3, 5, 4, 6, 5, 3, 4, 2)

        /** The heights of the wave, at every fourth unit. */
        private val WAVE = floatArrayOf(
            38f, 36.6f, 33.6f, 31.3f, 32.4f, 37.5f, 45.3f, 52.2f, 54.5f, 50f, 39.7f, 27.2f, 17.7f, 15.5f, 22f, 35f, 49.4f,
            59.4f, 61.2f, 54.3f, 41.7f, 28.7f, 20.5f, 19.6f, 25.5f, 34.9f, 43.3f, 47.7f, 47.2f, 43.3f, 39.2f, 37.1f, 38f,
        )
    }
}
