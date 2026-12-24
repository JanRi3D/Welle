package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import me.ri3d.welle.data.begin
import me.ri3d.welle.look.Palette

/** Two lines in each other, so that the ring shows on every background. */
private val RING = listOf(Color.BLACK to 8f, Color.WHITE to 4f)

/** Draws the ring that shows where a knob is, just inside of the [box], which gets smaller by that. */
internal fun Canvas.drawRing(kit: Kit, box: RectF, radius: Float, paint: Paint) {
    val inset = kit.px(4f)
    val r = maxOf(kit.px(radius), kit.px(12f)) - inset
    box.inset(inset, inset)
    for ((color, wide) in RING) {
        paint.color = color
        paint.strokeWidth = kit.px(wide)
        drawRoundRect(box, r, r, paint)
    }
}

/**
 * A board that can be tapped, held, and reached with a rotary knob. While it is pressed its plate
 * lights up; while the knob is on it, it has a ring that shows on every background.
 */
open class Tap(kit: Kit) : Board(kit) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ringBox = RectF()

    /**
     * How far the ring goes beyond the left and the right edge. A line needs that, as its text begins right at the edge.
     * The [Stage] draws such a ring, because no view can draw outside of the one it lies in.
     */
    var overhang = 0f

    init {
        isClickable = true
        isFocusable = true
        setWillNotDraw(false)
        // The system's own glow on focused views would cover the design.
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }

    override val drawsItself get() = true

    fun onTap(action: () -> Unit) = apply { setOnClickListener { action() } }

    fun onHold(action: () -> Unit) = apply {
        setOnLongClickListener {
            action()
            true
        }
    }

    /** Colours as the design uses them for buttons: a card, the chosen one of several, or the main button. */
    fun plate(fill: Int, border: Int, radius: Float) = apply {
        this.fill = fill
        this.border = border
        this.radius = radius
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        drawPlate(canvas, if (isPressed) lit(fill) else fill, border)
        drawContent(canvas)
        if (overhang == 0f && isFocused && !isInTouchMode) {
            ringBox.set(0f, 0f, width.toFloat(), height.toFloat())
            drawRing(canvas, ringBox)
        }
    }

    /** For buttons that draw themselves instead of having children. */
    protected open fun drawContent(canvas: Canvas) = Unit

    /** Draws the ring just inside of the [box], which gets smaller by that. */
    internal fun drawRing(canvas: Canvas, box: RectF) = canvas.drawRing(kit, box, radius, ring)

    companion object {
        /** The colour of a pressed plate: a little lighter on dark, a little darker on light. */
        fun lit(color: Int): Int {
            if (Color.alpha(color) == 0) return 0x33808080
            val bright = Color.red(color) * 3 + Color.green(color) * 6 + Color.blue(color) > 1400
            return mix(color, if (bright) Color.BLACK else Color.WHITE, .14f)
        }

        fun mix(a: Int, b: Int, part: Float): Int {
            fun between(x: Int, y: Int) = Math.round(x + (y - x) * part)
            return Color.argb(
                Color.alpha(a), between(Color.red(a), Color.red(b)),
                between(Color.green(a), Color.green(b)), between(Color.blue(a), Color.blue(b)),
            )
        }
    }
}

/**
 * A button with an icon, a text or both. The two stand in the middle, next to each other or, if it is
 * [stacked], one above the other. A text that is too long first gets smaller and then ends in "…".
 */
class Key(kit: Kit) : Tap(kit) {
    var icon: Glyph? by redraw(null)
    var iconSize by redraw(36f)
    var stroke by redraw(1.9f)
    /** Fills an icon that is made of lines, like the star of a saved station. */
    var solid by redraw(false)
    var text = ""
        set(value) {
            if (field == value) return
            // A screen reader says the text, unless the button was given another name.
            if (contentDescription?.toString().orEmpty() == field) contentDescription = value
            field = value
            invalidate()
        }
    var textSize by redraw(25f)
    var weight = Weight.SEMIBOLD
        set(value) {
            field = value
            paint.typeface = kit.font(value)
            invalidate()
        }
    var ink by redraw(0)
    var gap by redraw(9f)
    var stacked by redraw(false)
    /** The distance from the left edge, for buttons whose content starts there instead of standing in the middle. */
    var start by redraw(-1f)
    /** An icon at the right end, such as the arrow of a page button. */
    var tail: Glyph? by redraw(null)
    var tailSize by redraw(30f)

    private val pen = GlyphPen(kit)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = kit.font(Weight.SEMIBOLD) }

    /** The width the content needs, in units, without any padding. */
    fun wide(): Float {
        paint.textSize = kit.px(textSize)
        val textWide = if (text.isEmpty()) 0f else paint.measureText(text) / kit.k
        val iconWide = if (icon == null) 0f else iconSize
        val between = if (icon != null && text.isNotEmpty()) gap else 0f
        return (if (stacked) maxOf(textWide, iconWide) else textWide + iconWide + between) + if (tail == null) 0f else gap + tailSize
    }

    override fun drawContent(canvas: Canvas) {
        val icon = icon
        val between = if (icon != null && text.isNotEmpty()) kit.px(gap) else 0f
        val iconPx = if (icon == null) 0f else kit.px(iconSize)
        val tailPx = if (tail == null) 0f else kit.px(tailSize + gap)
        paint.color = ink
        paint.textSize = kit.px(textSize)
        var shown = text
        val pad = kit.px(if (start >= 0) start else 8f)
        // One pixel more, because the width that [wide] asked for was rounded.
        val room = width + 1 - 2 * minOf(pad, kit.px(16f)) - tailPx - if (stacked) 0f else iconPx + between
        if (paint.measureText(shown) > room) {
            val least = paint.textSize * .72f
            // Letters do not get narrower exactly as they get smaller, so one step may not be enough.
            do paint.textSize = maxOf(least, paint.textSize * minOf(.98f, room / paint.measureText(shown)))
            while (paint.textSize > least && paint.measureText(shown) > room)
            while (shown.length > 1 && paint.measureText(shown) > room) shown = shown.trimEnd('…').run { begin(length - 1) }.trimEnd() + "…"
        }
        val textWide = paint.measureText(shown)
        if (stacked) {
            val line = if (shown.isEmpty()) 0f else kit.px(textSize) * 1.16f
            val top = (height - iconPx - between - line) / 2
            if (icon != null) pen.draw(canvas, icon, (width - iconPx) / 2, top, iconSize, ink, stroke, solid)
            if (shown.isNotEmpty()) canvas.drawText(shown, (width - textWide) / 2, top + iconPx + between + baseline(line), paint)
            return
        }
        val left = if (start >= 0) pad else (width - iconPx - between - textWide - tailPx) / 2
        if (icon != null) pen.draw(canvas, icon, left, (height - iconPx) / 2, iconSize, ink, stroke, solid)
        if (shown.isNotEmpty()) canvas.drawText(shown, left + iconPx + between, baseline(height.toFloat()), paint)
        tail?.let {
            val size = kit.px(tailSize)
            val x = if (start >= 0) width - pad - size else left + iconPx + between + textWide + kit.px(gap)
            pen.draw(canvas, it, x, (height - size) / 2, tailSize, ink, 2.2f)
        }
    }

    /** Where the letters stand in a line of this height. */
    private fun baseline(line: Float) = (line - paint.textSize * 1.2f) / 2 + paint.textSize

    private fun <T> redraw(start: T) = kotlin.properties.Delegates.observable(start) { _, old, new -> if (old != new) invalidate() }
}

/** An ordinary button: a card in the colours of the screen. */
fun Kit.key(p: Palette, radius: Float, tap: () -> Unit) = Key(this).apply {
    plate(p.well, p.edge, radius)
    ink = p.fg
    onTap(tap)
}

/** The button that stands out in dialogs and settings: light on dark, or dark on light. */
fun Kit.strongKey(p: Palette, radius: Float, tap: () -> Unit) = Key(this).apply {
    plate(p.fg, 0, radius)
    ink = p.ground
    onTap(tap)
}
