package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup

/**
 * Puts its children where [arrange] says, in units of the design. All screens are made of boards.
 *
 * A board can have a plate: a filled, rounded background with a border, as the buttons and cards of
 * the design have. Like in CSS, the border lies inside.
 */
open class Board(val kit: Kit) : ViewGroup(kit.context) {
    private class Frame : LayoutParams(0, 0) {
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f
    }

    var fill = 0
        set(value) { if (field != value) { field = value; plateChanged() } }
    var border = 0
        set(value) { if (field != value) { field = value; plateChanged() } }
    var borderWidth = 2f
        set(value) { if (field != value) { field = value; plateChanged() } }
    var radius = 0f
        set(value) { if (field != value) { field = value; plateChanged() } }

    /** Rounds the corners on the left only, for tabs that touch the edge on the right. */
    var openRight = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var arranger: (Board.(w: Float, h: Float) -> Unit)? = null
    private var arranged = false

    /** The size in units. */
    val w get() = width / kit.k
    val h get() = height / kit.k

    init {
        clipToPadding = false
    }

    /** Sets the frames of the children with [at], for a board of this size. Called again when the size changes. */
    protected open fun arrange(w: Float, h: Float) {
        arranger?.invoke(this, w, h)
    }

    /** The same without a class of its own. */
    fun arranged(how: Board.(w: Float, h: Float) -> Unit) = apply {
        arranger = how
        rearrange()
    }

    /** Call this when something changed that [arrange] looks at, such as the length of a text. */
    fun rearrange() {
        arranged = false
        requestLayout()
    }

    fun <V : View> add(view: V): V = view.also { addView(it, Frame()) }

    /** Adds a view that never moves. */
    fun <V : View> add(view: V, x: Float, y: Float, w: Float, h: Float): V = add(view).also { it.at(x, y, w, h) }

    /** Places a child. Edges are rounded to whole pixels, so that neighbours neither overlap nor leave a gap. */
    fun View.at(x: Float, y: Float, w: Float, h: Float) {
        val frame = layoutParams as Frame
        if (frame.x == x && frame.y == y && frame.w == w && frame.h == h) return
        frame.x = x
        frame.y = y
        frame.w = w
        frame.h = h
        requestLayout()
    }

    val View.frameX get() = (layoutParams as Frame).x
    val View.frameY get() = (layoutParams as Frame).y
    val View.frameW get() = (layoutParams as Frame).w
    val View.frameH get() = (layoutParams as Frame).h

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = MeasureSpec.getSize(heightSpec)
        if (width != measuredWidth || height != measuredHeight) arranged = false
        setMeasuredDimension(width, height)
        if (!arranged) {
            arranged = true
            arrange(width / kit.k, height / kit.k)
        }
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val f = child.layoutParams as Frame
            child.measure(
                MeasureSpec.makeMeasureSpec(maxOf(0, edge(f.x + f.w) - edge(f.x)), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxOf(0, edge(f.y + f.h) - edge(f.y)), MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == GONE) continue
            val f = child.layoutParams as Frame
            child.layout(edge(f.x), edge(f.y), edge(f.x) + child.measuredWidth, edge(f.y) + child.measuredHeight)
        }
    }

    private fun edge(units: Float) = Math.round(units * kit.k)

    override fun generateDefaultLayoutParams(): LayoutParams = Frame()
    override fun checkLayoutParams(p: LayoutParams?) = p is Frame
    override fun generateLayoutParams(p: LayoutParams?): LayoutParams = Frame()
    override fun shouldDelayChildPressedState() = false

    private fun plateChanged() {
        setWillNotDraw(fill == 0 && border == 0 && !drawsItself)
        invalidate()
    }

    /** True for boards that draw more than their plate in [onDraw]. */
    protected open val drawsItself get() = false

    override fun onDraw(canvas: Canvas) = drawPlate(canvas, fill, border)

    protected fun drawPlate(canvas: Canvas, fill: Int, border: Int) {
        val r = kit.px(radius)
        val right = width + if (openRight) r else 0f
        if (fill != 0) {
            paint.style = Paint.Style.FILL
            paint.color = fill
            box.set(0f, 0f, right, height.toFloat())
            if (r > 0) canvas.drawRoundRect(box, r, r, paint) else canvas.drawRect(box, paint)
        }
        if (border != 0) {
            val line = kit.px(borderWidth)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = line
            paint.color = border
            box.set(line / 2, line / 2, right - line / 2, height - line / 2)
            canvas.drawRoundRect(box, r - line / 2, r - line / 2, paint)
        }
    }
}
