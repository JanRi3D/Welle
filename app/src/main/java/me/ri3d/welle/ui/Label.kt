package me.ri3d.welle.ui

import android.annotation.TargetApi
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.view.View
import kotlin.math.floor

enum class Align { START, CENTER, END }

/**
 * Text as the design sets it: every line is [line] units high, with the letters in the middle of it.
 *
 * Shows at most [maxLines] lines. A text that is too long first gets smaller, down to [least], and then
 * ends in "…". It sits at the top of the view unless [middle] or [bottom] is set.
 */
class Label(
    val kit: Kit,
    size: Float,
    weight: Weight = Weight.MEDIUM,
    line: Float = size * 1.2f,
    color: Int = 0,
    private val align: Align = Align.START,
    private val maxLines: Int = 1,
    private val middle: Boolean = false,
    private val bottom: Boolean = false,
    private val least: Float = size,
    /** Space between the letters, as a part of the size. */
    private val spacing: Float = 0f,
    /** All digits equally wide, so that a running number does not jump. */
    tabular: Boolean = false,
) : View(kit.context) {
    private class Setting(val size: Float, val lines: List<String>)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private var setting = Setting(size, emptyList())
    private var setFor = -1f

    var size = size
        set(value) {
            if (field == value) return
            field = value
            unset()
        }

    var line = line
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var color = color
        set(value) {
            if (field == value) return
            field = value
            paint.color = value
            invalidate()
        }

    var text = ""
        set(value) {
            if (field == value) return
            field = value
            contentDescription = value
            unset()
        }

    init {
        paint.typeface = kit.font(weight)
        paint.color = color
        if (Build.VERSION.SDK_INT >= 21) refine(spacing, tabular)
    }

    @TargetApi(21)
    private fun refine(spacing: Float, tabular: Boolean) {
        paint.letterSpacing = spacing
        // Spaced letters stay apart: without this "ffi" would become one piece.
        paint.fontFeatureSettings = listOfNotNull("'tnum'".takeIf { tabular }, "'liga' 0".takeIf { spacing != 0f }).joinToString()
    }

    private fun unset() {
        setFor = -1f
        invalidate()
    }

    /** The width of the text on a single line, in units. */
    fun wide(): Float {
        paint.textSize = kit.px(size)
        return measure(text) / kit.k
    }

    /** The number of lines the text takes when it is [width] units wide. The view can get a part of a pixel less than that. */
    fun linesFor(width: Float): Int = set(floor(kit.px(width) + .01f)).lines.size

    /** The height of the text when it is [width] units wide. */
    fun tall(width: Float): Float = linesFor(width) * line

    /** Sets the lines for a view of [width] pixels. A text that is less than one pixel too wide still fits. */
    private fun set(width: Float): Setting {
        if (setFor == width) return setting
        setFor = width
        var at = size
        while (true) {
            paint.textSize = kit.px(at)
            val lines = breakLines(text, width + 1)
            if (at <= least || lines.lastOrNull()?.endsWith("…") != true || text.endsWith("…")) {
                setting = Setting(at, lines)
                return setting
            }
            at = maxOf(least, at - 1)
        }
    }

    private fun measure(text: String): Float {
        if (!byLetter(text)) return paint.measureText(text)
        var wide = 0f
        eachLetter(text) { _, _, advance -> wide += advance }
        return wide
    }

    private fun breakLines(text: String, width: Float): List<String> {
        if (text.isEmpty()) return emptyList()
        val lines = ArrayList<String>()
        for (part in text.split('\n')) {
            var rest = part
            while (true) {
                if (lines.size == maxLines - 1) {
                    lines += shorten(rest, width)
                    return lines
                }
                val end = fitting(rest, width)
                lines += rest.substring(0, end).trimEnd()
                rest = rest.substring(end).trimStart()
                if (rest.isEmpty()) break
            }
        }
        return lines
    }

    /** How much of the text fits in one line, up to a space or a hyphen if there is one. */
    private fun fitting(text: String, width: Float): Int {
        if (measure(text) <= width) return text.length
        var end = 0
        var next = 0
        while (next < text.length) {
            next = text.indexOfAny(BREAKS, next).let { if (it < 0) text.length else it + 1 }
            if (measure(text.substring(0, next).trimEnd()) > width) break
            end = next
        }
        if (end > 0) return end
        return maxOf(most(text) { measure(text.substring(0, it)) <= width }, text.offsetByCodePoints(0, 1))
    }

    private fun shorten(text: String, width: Float): String {
        if (measure(text) <= width) return text
        return text.substring(0, most(text) { measure(text.substring(0, it).trimEnd() + "…") <= width }).trimEnd() + "…"
    }

    /** How many letters of a text that is too long can stay. */
    private inline fun most(text: String, fits: (Int) -> Boolean): Int {
        var least = 0
        var most = text.length - 1
        while (least < most) {
            val half = (least + most + 1) / 2
            if (fits(half)) least = half else most = half - 1
        }
        return whole(text, least)
    }

    /** Not between the two halves of an emoji. */
    private fun whole(text: String, end: Int) =
        if (end in 1 until text.length && text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end - 1 else end

    override fun onDraw(canvas: Canvas) {
        val setting = set(width.toFloat())
        paint.textSize = kit.px(setting.size)
        // A smaller text keeps its proportions.
        val high = kit.px(line * setting.size / size)
        val top = when {
            middle -> (height - high * setting.lines.size) / 2
            bottom -> height - high * setting.lines.size
            else -> 0f
        }
        // Barlow reaches from one size above the baseline to a fifth of it below.
        val base = top + (high - paint.textSize * 1.2f) / 2 + paint.textSize
        for ((i, line) in setting.lines.withIndex()) {
            val x = when (align) {
                Align.START -> 0f
                Align.CENTER -> (width - measure(line)) / 2
                Align.END -> width - measure(line)
            }
            draw(canvas, line, x, base + i * high)
        }
    }

    private fun draw(canvas: Canvas, line: String, x: Float, y: Float) {
        if (!byLetter(line)) return canvas.drawText(line, x, y, paint)
        var at = x
        eachLetter(line) { from, to, advance ->
            canvas.drawText(line, from, to, at, y, paint)
            at += advance
        }
    }

    /** Before Android 5 the paint knows no letter spacing. Scripts that join their letters stay without it there. */
    private fun byLetter(text: String) = spacing != 0f && Build.VERSION.SDK_INT < 21 && text.none { it.code in 0x590..0x1DFF }

    private inline fun eachLetter(text: String, letter: (from: Int, to: Int, advance: Float) -> Unit) {
        var from = 0
        while (from < text.length) {
            val to = text.offsetByCodePoints(from, 1)
            val next = if (to < text.length) text.offsetByCodePoints(to, 1) else to
            // The width of the pair without the second letter, so that "Tr" stays as close as the font wants it.
            letter(from, to, paint.measureText(text, from, next) - paint.measureText(text, to, next) + spacing * paint.textSize)
            from = to
        }
    }

    private companion object {
        val BREAKS = charArrayOf(' ', '-', '–', '/')
    }
}
