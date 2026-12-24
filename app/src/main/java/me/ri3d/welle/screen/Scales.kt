package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Weight

/** What the dial and the ruler share: rows of ticks, a needle and small labels. */
abstract class ScaleView(protected val kit: Kit, protected val palette: Palette, protected val scale: Float, label: Float) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pin = RectF()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = kit.font(Weight.SEMIBOLD)
        textSize = kit.px(label)
    }

    /** The width in units. */
    protected val wide get() = width / kit.k

    /** Lines for [Canvas.drawLines]: at each of [places], from [top] to [bottom]. */
    protected fun ticks(places: List<Float>, top: Float, bottom: Float) = FloatArray(places.size * 4) { i ->
        when (i % 4) {
            1 -> kit.px(top * scale)
            3 -> kit.px(bottom * scale)
            else -> kit.px(places[i / 4])
        }
    }

    protected fun drawTicks(canvas: Canvas, ticks: FloatArray, stroke: Float, color: Int, count: Int = ticks.size) {
        paint.strokeWidth = kit.px(stroke * scale)
        paint.color = color
        canvas.drawLines(ticks, 0, count, paint)
    }

    /** On light skies the needle has a dark rim, or it would be hard to see. */
    protected fun drawNeedle(canvas: Canvas, x: Float, bottom: Float, color: Int) {
        if (palette.light) drawPin(canvas, x, bottom, 6.5f, palette.fg)
        drawPin(canvas, x, bottom, 4f, color)
    }

    private fun drawPin(canvas: Canvas, x: Float, bottom: Float, radius: Float, color: Int) {
        val r = kit.px(radius * scale)
        pin.set(kit.px(x) - r, kit.px(6 * scale) - r, kit.px(x) + r, kit.px(bottom * scale) + r)
        paint.color = color
        canvas.drawRoundRect(pin, r, r, paint)
    }

    protected fun write(canvas: Canvas, words: String, x: Float, y: Float, color: Int, align: Paint.Align) {
        text.color = color
        text.textAlign = align
        canvas.drawText(words, kit.px(x), kit.px(y), text)
    }
}

/** The DAB band from 5A to 13F: the frequencies that carry stations, and a needle at the one that is tuned. */
class Dial(kit: Kit, palette: Palette, block: ScaleBlock, private val labelled: Boolean) : ScaleView(kit, palette, block.scale, block.label) {
    private val labelY = block.labelY
    private var small = FloatArray(0)
    private var tall = FloatArray(0)
    private var stations = FloatArray(0)

    /** The tuned place on the dial, or -1 for no needle. */
    var place = -1
        set(value) { if (field != value) { field = value; invalidate() } }

    /** The needle is grey while nothing is received there. */
    var quiet = false
        set(value) { if (field != value) { field = value; invalidate() } }

    /** The places that carry stations. */
    var marks: Set<Int> = emptySet()
        set(value) { if (field != value) { field = value; measureMarks(); invalidate() } }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        // On small displays three ticks for each place would run into each other.
        val count = PLACES * if (wide / PLACES < 15) 2 else 3
        small = ticks(List(count) { (it + .5f) * wide / count }, 30f, 50f)
        tall = ticks(List(BLOCKS) { at(it * 4) }, 12f, 50f)
        measureMarks()
    }

    private fun measureMarks() {
        stations = ticks(marks.map(::at), 12f, 50f)
    }

    private fun at(place: Int) = (place + .5f) * wide / PLACES

    override fun onDraw(canvas: Canvas) {
        drawTicks(canvas, small, 2.6f, palette.tick)
        drawTicks(canvas, tall, 3.8f, palette.tick)
        drawTicks(canvas, stations, 5f, palette.fg)
        if (labelled) for (i in 0 until BLOCKS) {
            write(canvas, (5 + i).toString(), at(i * 4), labelY, palette.muted, Paint.Align.CENTER)
        }
        if (place >= 0) drawNeedle(canvas, at(place), 54f, if (quiet) palette.muted else palette.main)
    }

    private companion object {
        /** The regular channels, see [me.ri3d.welle.data.Band.dial]. */
        const val PLACES = 38

        /** Channel 5 to channel 13, of four places each. */
        const val BLOCKS = 9
    }
}

/** The last minutes in memory: how far back they reach and where the listener is. The right end is live. */
class Ruler(kit: Kit, palette: Palette, block: ScaleBlock, private val seconds: Int) : ScaleView(kit, palette, block.scale, block.label) {
    private val labelY = block.labelY
    private val label = block.label
    private val start = kit.text(R.string.radio_minutes, seconds / 60)
    private val end = kit.text(R.string.radio_live)
    private var ticks = FloatArray(0)
    private var minutes = FloatArray(0)

    var behind = 0
        set(value) { if (field != value) { field = value; invalidate() } }
    var kept = 0
        set(value) { if (field != value) { field = value; invalidate() } }

    // Tick 0 is live, the last one is as far back as the memory can reach.
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val places = List(TICKS + 1) { at(it * seconds / TICKS) }
        ticks = ticks(places, 30f, 50f)
        minutes = ticks(places.filterIndexed { i, _ -> i % 6 == 0 }, 12f, 50f)
    }

    private fun at(second: Int) = 4 + (1 - second / seconds.toFloat()) * (wide - 8)

    override fun onDraw(canvas: Canvas) {
        drawTicks(canvas, ticks, 2.6f, palette.tick)
        drawTicks(canvas, minutes, 3.8f, palette.tick)
        val filled = minOf(TICKS, maxOf(kept, behind) * TICKS / seconds)
        drawTicks(canvas, ticks, 3f, palette.fg, (filled + 1) * 4)
        drawTicks(canvas, minutes, 3f, palette.fg, (filled / 6 + 1) * 4)
        val x = at(minOf(behind, seconds))
        drawNeedle(canvas, x, 47f, palette.main)
        write(canvas, start, 0f, labelY, palette.muted, Paint.Align.LEFT)
        write(canvas, end, wide, labelY, palette.muted, Paint.Align.RIGHT)
        // The words under the needle keep clear of those at the ends.
        val words = kit.text(R.string.radio_behind, "${behind / 60}:${(behind % 60).toString().padStart(2, '0')}")
        write(canvas, words, x.coerceIn(8 * label, wide - 7 * label), labelY, palette.fg, Paint.Align.CENTER)
    }

    private companion object {
        const val TICKS = 60
    }
}

/** Four bars for the reception, 0 to 4 of them lit. */
class SignalBars(private val kit: Kit, private val palette: Palette, private val size: Float) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var level = 0
        set(value) { if (field != value) { field = value; invalidate() } }

    override fun onDraw(canvas: Canvas) {
        val unit = kit.px(size) / 24
        val left = (width - 24 * unit) / 2
        val top = (height - 24 * unit) / 2
        for (i in 0 until 4) {
            paint.color = if (level > i) palette.fg else palette.tick
            val x = left + (2 + 5.5f * i) * unit
            canvas.drawRect(x, top + TOPS[i] * unit, x + 3.6f * unit, top + 21 * unit, paint)
        }
    }

    private companion object {
        val TOPS = floatArrayOf(16f, 12f, 8f, 3.5f)
    }
}
