package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import me.ri3d.welle.look.Palette

// The controls of the settings. They always have the colours of Palette.SETTINGS.

private val P = Palette.SETTINGS
private val OFF_RING = Palette.hex("#7FA09A")

/** On or off. It only shows the state; the whole row it stands in is what one taps. */
class Switch(private val kit: Kit, on: Boolean, private val palette: Palette = P) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    var on = on
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val unit = height / HEIGHT
        val line = 2 * unit
        box.set(line / 2, line / 2, width - line / 2, height - line / 2)
        paint.color = if (on) palette.fg else if (palette === P) OFF_RING else palette.muted
        paint.style = if (on) Paint.Style.FILL_AND_STROKE else Paint.Style.STROKE
        paint.strokeWidth = line
        canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (on) palette.ground else palette.muted
        canvas.drawCircle((if (on) 61 else 23) * unit, height / 2f, 17 * unit, paint)
    }

    companion object {
        const val WIDTH = 84f
        const val HEIGHT = 46f
    }
}

/** The ring in front of or behind one of several choices. */
class Ring(private val kit: Kit, on: Boolean) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var on = on
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val line = kit.px(3f)
        paint.color = if (on) P.fg else OFF_RING
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        canvas.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f - line / 2, paint)
        if (!on) return
        paint.style = Paint.Style.FILL
        canvas.drawCircle(width / 2f, height / 2f, kit.px(9f), paint)
    }

    companion object {
        const val SIZE = 38f
    }
}

/** A few short choices side by side, one of them chosen. [corner] is the radius of the frame, [least] the width that each choice has at least. */
class Segments(
    kit: Kit, options: List<String>, chosen: Int, private val high: Float = 56f, private val size: Float = 20f,
    private val pad: Float = 12f, private val corner: Float = 18f, private val least: Float = 62f, private val pick: (Int) -> Unit,
) : Board(kit) {
    private val keys = options.mapIndexed { i, option ->
        add(Key(kit)).apply {
            text = option
            textSize = size
            radius = corner - 4
            onTap { choose(i) }
        }
    }

    /** The width the control wants. */
    val wide: Float get() = keys.sumOf { keyWide(it).toDouble() }.toFloat() + 8

    /** The height, with the border. */
    val tall get() = high + 8

    var chosen = chosen
        set(value) {
            field = value
            paint()
        }

    init {
        fill = P.ground
        border = P.edge
        radius = corner
        paint()
    }

    private fun choose(i: Int) {
        if (i == chosen) return
        chosen = i
        pick(i)
    }

    private fun paint() = keys.forEachIndexed { i, key ->
        key.fill = if (i == chosen) P.fg else 0
        key.ink = if (i == chosen) P.ground else P.fg
        key.isSelected = i == chosen
    }

    private fun keyWide(key: Key) = maxOf(least, key.wide() + 2 * pad)

    override fun arrange(w: Float, h: Float) {
        // If there is less room than wanted, all keys give way alike.
        val part = minOf(1f, (w - 8) / (wide - 8))
        var x = 4f
        for (key in keys) {
            val keyW = keyWide(key) * part
            key.at(x, 4f, keyW, h - 8)
            x += keyW
        }
    }
}

/** A number with a button for less and one for more. */
class Stepper(kit: Kit, value: String, lessName: String, moreName: String, less: () -> Unit, more: () -> Unit) : Board(kit) {
    private val shown = Label(kit, 24f, Weight.SEMIBOLD, color = P.fg, align = Align.CENTER, middle = true, tabular = true)
    private val keys = listOf(Triple(Glyph.MINUS, lessName, less), Triple(Glyph.PLUS, moreName, more)).map { (glyph, name, action) ->
        add(Key(kit)).apply {
            icon = glyph
            iconSize = 28f
            stroke = 2.4f
            ink = P.fg
            fill = P.sky
            radius = 14f
            contentDescription = name
            onTap(action)
        }
    }

    var value by shown::text

    init {
        fill = P.ground
        border = P.edge
        radius = 18f
        add(shown)
        shown.text = value
    }

    override fun arrange(w: Float, h: Float) {
        keys[0].at(4f, 4f, 64f, h - 8)
        shown.at(68f, 4f, w - 136, h - 8)
        keys[1].at(w - 68, 4f, 64f, h - 8)
    }

    companion object {
        const val WIDTH = 212f
        const val HEIGHT = 64f
    }
}

/** A line to type in. [done] runs when the listener finishes typing on the keyboard. */
class Field(private val kit: Kit, p: Palette, hint: String, private val radius: Float, size: Float, padLeft: Float, padRight: Float = padLeft, done: (() -> Unit)? = null) : EditText(kit.context) {
    private val pad = padLeft to padRight
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ringBox = RectF()

    init {
        background = Plate(kit, p.well, p.edge, radius)
        typeface = kit.font(Weight.MEDIUM)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, kit.px(size))
        setTextColor(p.fg)
        setHintTextColor(p.muted)
        this.hint = hint
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine()
        setPadding(Math.round(kit.px(pad.first)), 0, Math.round(kit.px(pad.second)), 0)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        // Without these the keyboard of a wide screen hides the whole page behind its own text field.
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            if (done == null) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE
        if (done != null) setOnEditorActionListener { _, _, _ -> done(); true }
    }

    /** Where a knob goes on from and what has to stay above the keyboard: the whole field, not only the cursor in it. */
    override fun getFocusedRect(rect: Rect) = rect.set(0, 0, width, height)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isFocused || isInTouchMode) return
        ringBox.set(0f, 0f, width.toFloat(), height.toFloat())
        // A long text scrolls what is drawn, but not the ring.
        ringBox.offset(scrollX.toFloat(), scrollY.toFloat())
        canvas.drawRing(kit, ringBox, radius, ring)
    }
}
