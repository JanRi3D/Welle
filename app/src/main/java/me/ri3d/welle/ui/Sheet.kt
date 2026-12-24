package me.ri3d.welle.ui

import android.view.KeyEvent
import android.view.View
import me.ri3d.welle.look.Palette

/**
 * A question on top of a screen, in the colours of the settings. A tap beside it or the back button
 * closes it. Show it with [Host.show].
 */
class Sheet(
    kit: Kit,
    private val boxWidth: Float = 820f,
    private val padTop: Float = 34f,
    private val padSide: Float = 42f,
    private val padBottom: Float = 42f,
) : Board(kit) {
    private class Part(val view: View, val above: Float, val high: (Float) -> Float)

    private val parts = ArrayList<Part>()
    private val box = Board(kit).apply {
        fill = P.sky
        border = P.edge
        radius = 32f
        isClickable = true
        isFocusable = false
    }

    /** Runs when the sheet goes away, whatever the reason. */
    var closed: () -> Unit = {}

    /** Takes the sheet away. Whoever shows it sets this. */
    var dismiss: () -> Unit = {}

    /** While set, keys of the steering wheel go here instead of closing or doing their job. */
    var keys: ((KeyEvent) -> Boolean)? = null

    init {
        fill = Palette.SCRIM
        setOnClickListener { dismiss() }
        // Since Android 8 whatever can be tapped also takes the focus, unless it is told not to.
        isFocusable = false
        add(box)
        box.arranged { w, _ ->
            var y = padTop
            val inner = w - 2 * padSide
            for (part in parts) {
                y += part.above
                val high = part.high(inner)
                part.view.at(padSide, y, inner, high)
                y += high
            }
        }
    }

    /** Puts something under what is there already. [high] gets the width and tells the height. */
    fun part(view: View, above: Float = 0f, high: (width: Float) -> Float) = apply {
        box.add(view)
        parts += Part(view, above, high)
        box.rearrange()
        rearrange()
    }

    fun title(text: String, size: Float = 36f, line: Float = 44f) = apply {
        val label = Label(kit, size, Weight.SEMIBOLD, line, P.fg, maxLines = 3).also { it.text = text }
        part(label) { label.tall(it) }
    }

    fun prose(text: String, above: Float = 14f, size: Float = 23f, line: Float = 30f, weight: Weight = Weight.REGULAR) = apply {
        val label = Label(kit, size, weight, line, Palette.PROSE, maxLines = 12).also { it.text = text }
        part(label, above) { label.tall(it) }
    }

    enum class Style { STRONG, PLAIN, DANGER }

    /** A row of buttons of the same width. */
    fun buttons(vararg buttons: Triple<String, Style, () -> Unit>, high: Float = 84f, size: Float = 26f, above: Float = 40f, gap: Float = 12f) = apply {
        val row = Board(kit)
        val keys = buttons.map { (text, style, action) -> row.add(button(text, style, size, action)) }
        row.arranged { w, h ->
            val each = (w - gap * (keys.size - 1)) / keys.size
            keys.forEachIndexed { i, key -> key.at(i * (each + gap), 0f, each, h) }
        }
        part(row, above) { high }
    }

    private fun button(text: String, style: Style, size: Float, action: () -> Unit) = Key(kit).apply {
        this.text = text
        textSize = size
        when (style) {
            Style.STRONG -> plate(P.fg, 0, 20f).also { ink = P.ground }
            Style.PLAIN -> plate(P.ground, P.edge, 20f).also { ink = P.fg }
            Style.DANGER -> plate(P.sky, Palette.DANGER_EDGE, 20f).also { ink = Palette.DANGER_TEXT }
        }
        onTap(action)
    }

    override fun arrange(w: Float, h: Float) {
        val wide = minOf(boxWidth, w - 40)
        val inner = wide - 2 * padSide
        val high = minOf(h, padTop + padBottom + parts.sumOf { (it.above + it.high(inner)).toDouble() }.toFloat())
        box.at((w - wide) / 2, (h - high) / 2, wide, high)
    }

    private companion object {
        val P = Palette.SETTINGS
    }
}
