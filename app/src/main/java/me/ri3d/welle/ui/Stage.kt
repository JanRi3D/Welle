package me.ri3d.welle.ui

import android.annotation.TargetApi
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import me.ri3d.welle.data.Edges

/**
 * The whole window: the screen, kept clear of a notch and of system bars as the listener chose, and
 * dialogs on top of it. [resized] runs when the space for screens changed.
 */
class Stage(private val activity: Activity, private val resized: () -> Unit) : FrameLayout(activity) {
    /** Holds the screen. */
    val content = FrameLayout(activity)

    /** Holds dialogs and short messages, which may lie over everything. */
    val cover = FrameLayout(activity)

    private val paint = Paint()
    private val ringBox = RectF()
    private val seen = Rect()
    private val margins = Rect()
    private var told = 0 to 0

    /** The colours of the strips left and right of the screen. */
    var sides = 0 to 0
        set(value) { field = value; invalidate() }

    /** A dialog lies over the screen: keys and screen readers do not reach what is behind it. */
    var covered = false
        set(value) {
            field = value
            content.descendantFocusability = if (value) FOCUS_BLOCK_DESCENDANTS else FOCUS_BEFORE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 19) {
                content.importantForAccessibility = if (value) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
        }

    var edges = Edges.NOTCH
        set(value) {
            field = value
            apply()
        }

    /** The pixels that screens may use. */
    val innerWidth get() = width - margins.left - margins.right
    val innerHeight get() = height - margins.top - margins.bottom

    init {
        setWillNotDraw(false)
        addView(content)
        addView(cover)
        if (Build.VERSION.SDK_INT >= 20) followInsets()
    }

    /** Hides or shows the bars of the system. They come back after a dialog or the keyboard, so call it again then. */
    fun apply() {
        val window = activity.window
        if (Build.VERSION.SDK_INT >= 28) {
            // The screen reaches into the cutout; the margins keep what matters clear of it.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        when {
            Build.VERSION.SDK_INT >= 30 -> hideBars()
            Build.VERSION.SDK_INT >= 19 -> hideOldBars()
            // Android 4.1 to 4.3 can hide the navigation bar only until the next touch.
            edges == Edges.SHOW_ALL -> window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            else -> window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        if (Build.VERSION.SDK_INT >= 20) requestApplyInsets()
    }

    @TargetApi(30)
    private fun hideBars() {
        activity.window.setDecorFitsSystemWindows(false)
        val bars = activity.window.insetsController ?: return
        bars.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        when (edges) {
            Edges.SHOW_ALL -> bars.show(WindowInsets.Type.systemBars())
            Edges.HIDE_STATUS -> {
                bars.hide(WindowInsets.Type.statusBars())
                bars.show(WindowInsets.Type.navigationBars())
            }
            Edges.NOTCH, Edges.FULL -> bars.hide(WindowInsets.Type.systemBars())
        }
    }

    @TargetApi(19)
    @Suppress("DEPRECATION")
    private fun hideOldBars() {
        activity.window.decorView.systemUiVisibility = when (edges) {
            Edges.SHOW_ALL -> 0
            Edges.HIDE_STATUS -> SYSTEM_UI_FLAG_FULLSCREEN or SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            Edges.NOTCH, Edges.FULL -> SYSTEM_UI_FLAG_FULLSCREEN or SYSTEM_UI_FLAG_HIDE_NAVIGATION or SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        }
    }

    @TargetApi(20)
    private fun followInsets() = setOnApplyWindowInsetsListener { _, insets ->
        val now = Rect()
        // Before Android 11 the system itself keeps the window between visible bars.
        if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).let { now.set(it.left, it.top, it.right, it.bottom) }
        if (Build.VERSION.SDK_INT >= 28 && edges != Edges.FULL) cutout()?.let {
            now.set(maxOf(now.left, it.left), maxOf(now.top, it.top), maxOf(now.right, it.right), maxOf(now.bottom, it.bottom))
        }
        if (now != margins) {
            margins.set(now)
            requestLayout()
            tell()
        }
        insets
    }

    @TargetApi(28)
    private fun cutout() = rootWindowInsets?.displayCutout?.run { Rect(safeInsetLeft, safeInsetTop, safeInsetRight, safeInsetBottom) }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = tell()

    private fun tell() {
        val size = innerWidth to innerHeight
        if (size == told || size.first <= 0 || size.second <= 0) return
        told = size
        // Screens cannot be replaced in the middle of a layout.
        post(resized)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(w, h)
        content.measure(exactly(w - margins.left - margins.right), exactly(h - margins.top - margins.bottom))
        cover.measure(exactly(w), exactly(h))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        content.layout(margins.left, margins.top, margins.left + content.measuredWidth, margins.top + content.measuredHeight)
        cover.layout(0, 0, r - l, b - t)
    }

    private fun exactly(pixels: Int) = MeasureSpec.makeMeasureSpec(maxOf(0, pixels), MeasureSpec.EXACTLY)

    override fun onDraw(canvas: Canvas) {
        paint.color = sides.first
        canvas.drawRect(0f, 0f, width / 2f, height.toFloat(), paint)
        paint.color = sides.second
        canvas.drawRect(width / 2f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    /** The ring that a rotary knob has on a line of text, see [Tap.overhang]. */
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val line = lineWithKnob() ?: return
        if (!line.getLocalVisibleRect(seen)) return
        offsetDescendantRectToMyCoords(line, seen)
        ringBox.set(seen)
        ringBox.inset(-line.kit.px(line.overhang), 0f)
        line.drawRing(canvas, ringBox)
    }

    private fun lineWithKnob() = if (isInTouchMode) null else (findFocus() as? Tap)?.takeIf { it.overhang > 0 }

    /** The ring goes along when the knob moves on, and when the line moves. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.run {
            addOnGlobalFocusChangeListener { _, _ -> invalidate() }
            addOnTouchModeChangeListener { invalidate() }
            addOnScrollChangedListener { if (lineWithKnob() != null) invalidate() }
            addOnGlobalLayoutListener { if (lineWithKnob() != null) invalidate() }
        }
    }

    companion object {
        fun ViewGroup.fillWith(view: View) = addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}
