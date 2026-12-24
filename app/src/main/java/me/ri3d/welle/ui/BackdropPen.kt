package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.look.Palette
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws the sound: as bars, as rays, as bricks or as a wave. The levels go from low to high notes, each 0 to 1.
 *
 * All of it is made of rectangles, lines and circles that keep their size. Android 4 draws everything else in software
 * whenever its form is a new one, and that is too much for something that moves.
 */
class BackdropPen {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val lines = FloatArray(4 * STEPS)

    /** Fills a field of [width] × [height] pixels. [time] in milliseconds moves the wave. */
    fun draw(canvas: Canvas, what: Backdrop, levels: FloatArray, width: Float, height: Float, color: Int, time: Long) {
        val scale = minOf(width / WIDE, height / HIGH)
        val x = (width - WIDE * scale) / 2
        val y = (height - HIGH * scale) / 2
        paint.style = Paint.Style.FILL
        paint.color = color
        when (what) {
            Backdrop.BARS, Backdrop.RAINBOW -> bars(canvas, levels, x, y, scale, what == Backdrop.RAINBOW)
            Backdrop.CIRCLE -> rays(canvas, levels, x, y, scale)
            Backdrop.EQUALISER -> bricks(canvas, levels, x, y, scale, columns = 24, gap = 4.2f, high = 9f, rows = 16, red = 99)
            Backdrop.RETRO -> bricks(canvas, levels, x, y, scale, columns = 12, gap = 6f, high = 20f, rows = 9, red = 6)
            Backdrop.WAVES -> wave(canvas, levels, x, y, scale, time)
            Backdrop.NONE, Backdrop.OWN -> Unit
        }
    }

    private fun bars(canvas: Canvas, levels: FloatArray, x: Float, y: Float, scale: Float, coloured: Boolean) {
        val pitch = (WIDE - 11.2f) / levels.size
        for (i in levels.indices) {
            if (coloured) paint.color = RAINBOW[i * RAINBOW.size / levels.size]
            val left = 8 + i * pitch
            val high = 10 + levels[i] * TALLEST
            box.set(x + left * scale, y + (BASE - high) * scale, x + (left + pitch * .617f) * scale, y + BASE * scale)
            stick(canvas)
        }
    }

    /** The low notes at the top, the high ones at the bottom, the same on both sides. */
    private fun rays(canvas: Canvas, levels: FloatArray, x: Float, y: Float, scale: Float) {
        val thick = 6 * scale
        canvas.save()
        canvas.translate(x + WIDE / 2 * scale, y + HIGH / 2 * scale)
        for (i in 0 until RAYS) {
            val fromTop = minOf(i, RAYS - i)
            val level = levels[fromTop * (levels.size - 1) / (RAYS / 2)]
            box.set(-thick, -(78 + level * 68) * scale, thick, -44 * scale)
            stick(canvas)
            canvas.rotate(360f / RAYS)
        }
        canvas.restore()
    }

    /** Fills the [box] with a bar that is round at both ends. */
    private fun stick(canvas: Canvas) {
        val r = box.width() / 2
        canvas.drawRect(box.left, box.top + r, box.right, box.bottom - r, paint)
        canvas.drawCircle(box.left + r, box.top + r, r, paint)
        canvas.drawCircle(box.left + r, box.bottom - r, r, paint)
    }

    private fun bricks(canvas: Canvas, levels: FloatArray, x: Float, y: Float, scale: Float, columns: Int, gap: Float, high: Float, rows: Int, red: Int) {
        val pitch = (WIDE - 12) / columns
        val color = paint.color
        for (i in 0 until columns) {
            // With fewer columns than levels, the loudest of its levels counts.
            var level = 0f
            for (j in i * levels.size / columns until (i + 1) * levels.size / columns) level = maxOf(level, levels[j])
            val left = x + (6 + i * pitch) * scale
            val lit = 1 + (level * (rows - 1)).roundToInt()
            for (row in 0 until lit) {
                paint.color = if (row >= red) RAINBOW[0] else color
                val bottom = y + (BASE + 6 - row * (high + gap)) * scale
                canvas.drawRect(left, bottom - high * scale, left + (pitch - gap) * scale, bottom, paint)
            }
        }
    }

    private fun wave(canvas: Canvas, levels: FloatArray, x: Float, y: Float, scale: Float, time: Long) {
        val third = levels.size / 3
        fun loud(from: Int): Float {
            var sum = 0f
            for (i in from until from + third) sum += levels[i]
            return sum / third
        }
        val low = loud(0) * 90
        val middle = loud(third) * 60
        val top = loud(2 * third) * 36
        val turn = time / 1000.0
        val thick = 10 * scale
        var lastX = 0f
        var lastY = 0f
        for (i in 0..STEPS) {
            val along = i / STEPS.toDouble()
            // Still at both ends, so that it looks like a string.
            val open = sin(PI * along)
            val high = open * (low * sin(2 * PI * (1.6 * along + .5 * turn)) + middle * sin(2 * PI * (3.4 * along - .8 * turn)) + top * sin(2 * PI * (7.1 * along + 1.3 * turn)))
            val px = x + (12 + (WIDE - 24) * along.toFloat()) * scale
            val py = y + (HIGH / 2 - high.toFloat()) * scale
            // The joints and both ends are round.
            canvas.drawCircle(px, py, thick / 2, paint)
            if (i > 0) {
                val at = 4 * (i - 1)
                lines[at] = lastX
                lines[at + 1] = lastY
                lines[at + 2] = px
                lines[at + 3] = py
            }
            lastX = px
            lastY = py
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thick
        canvas.drawLines(lines, paint)
    }

    companion object {
        /** The field all of them are designed on. */
        private const val WIDE = 400f
        private const val HIGH = 300f
        private const val BASE = 258f
        private const val TALLEST = 205f
        private const val RAYS = 24
        private const val STEPS = 80

        val RAINBOW = IntArray(12) { i ->
            Palette.hex(
                arrayOf(
                    "#E5605A", "#E98A4A", "#E9B94A", "#B9CF55", "#6CC46A", "#4DBFA4",
                    "#4DA9D6", "#5A83E0", "#7F6AE0", "#A963DA", "#CF62BE", "#DF6090",
                )[i],
            )
        }
    }
}
