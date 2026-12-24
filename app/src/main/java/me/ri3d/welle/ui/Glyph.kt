package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** The icons of the design, on a field of 24 × 24. [filled] ones are areas, all others are lines. */
enum class Glyph(private val data: String, val filled: Boolean = false, val letters: String = "") {
    // Getting around
    ARROW_BACK("M19 12H5M12 19l-7-7 7-7"),
    ARROW_UP("M12 20V5M5 12l7-7 7 7"),
    CHEVRON("M9 5l7 7-7 7"),
    CHEVRON_DOWN("M5 9l7 7 7-7"),
    LIST("M8.5 6H21M8.5 12H21M8.5 18H21M3.5 6h.01M3.5 12h.01M3.5 18h.01"),
    HOME("M3 11.5 12 4l9 7.5M5.5 9.5V20h13V9.5M10 20v-6h4v6"),
    GEAR(
        "M10.21 4.82L10.47 2.32L13.53 2.32L13.79 4.82L15.81 5.66L17.76 4.07L19.93 6.24L18.34 8.19L19.18 10.21L21.68 10.47" +
            "L21.68 13.53L19.18 13.79L18.34 15.81L19.93 17.76L17.76 19.93L15.81 18.34L13.79 19.18L13.53 21.68L10.47 21.68" +
            "L10.21 19.18L8.19 18.34L6.24 19.93L4.07 17.76L5.66 15.81L4.82 13.79L2.32 13.53L2.32 10.47L4.82 10.21L5.66 8.19" +
            "L4.07 6.24L6.24 4.07L8.19 5.66zM12 8.7a3.3 3.3 0 1 0 0 6.6 3.3 3.3 0 0 0 0-6.6z",
    ),

    // Playing
    PLAY("M7.5 4.5v15l11.5-7.5z", filled = true),
    PAUSE("M6.5 4.5h3.6v15H6.5zM13.9 4.5h3.6v15h-3.6z", filled = true),
    PREVIOUS("M18.5 5v14L8.5 12zM5.5 5h2.2v14H5.5z", filled = true),
    NEXT("M5.5 5v14l10-7zM16.3 5h2.2v14h-2.2z", filled = true),
    BACK_30("M3.5 4v5h5M4 9a9 9 0 1 1-1 4", letters = "30"),

    // Radio
    STAR("M12 3l2.7 5.8 6.3.8-4.6 4.3 1.2 6.2L12 17l-5.6 3.1 1.2-6.2L3 9.6l6.3-.8z"),
    KEEP_SONG("M9 18V5l11-2v7M6.5 15.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM17.5 13v8M13.5 17h8"),
    GLOBE("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM2 12h20M12 2q5 5 5 10t-5 10q-5-5-5-10t5-10z"),
    SCAN("M3 8v8M6 11v5M9 11v5M12 5v14M15 11v5M18 11v5M21 8v8"),
    ANTENNA("M22 12h-4l-3 9L9 3l-3 9H2"),
    USB("M12 21V3M9 6l3-3 3 3M12 17l-5-3v-3M12 14l5-3V8M5.5 9.5h3v3h-3zM15.5 5.5h3v3h-3z"),

    // Doing something
    SEARCH("M10.5 4a6.5 6.5 0 1 0 0 13 6.5 6.5 0 0 0 0-13zM15.5 15.5 21 21"),
    AGAIN("M20 5v5h-5M19.5 10A8 8 0 1 0 20 14"),
    CHECK("M4 12.5l5.5 5.5L20 7"),
    CROSS("M6 6l12 12M18 6 6 18"),
    PLUS("M12 4v16M4 12h16"),
    MINUS("M5 12h14"),
    BIN("M4 6h16M9 6V3h6v3M6.5 6l1 15h9l1-15"),
    SAVE("M12 3v11M7.5 10 12 14.5 16.5 10M4 16v5h16v-5"),
    OPEN("M12 15V3M7.5 7.5 12 3l4.5 4.5M4 16v5h16v-5"),
    SWAP("M7 4 3 8l4 4M3 8h14M17 12l4 4-4 4M21 16H7"),
    FILE("M6 2h8l4 4v16H6zM14 2v4h4"),
    FOLDER("M3 5h6l2 3h10v11H3z"),

    // Pages of the settings
    SLIDERS("M4 7h9M17 7h3M4 17h3M11 17h9M15 4.5v5M9 14.5v5"),
    WHEEL("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM2.2 10q3.8-.4 7.2 2M21.8 10q-3.8-.4-7.2 2M12 15v7"),
    PICTURE("M3 4h18v16H3zM3 16l5-5 4 4 3-3 6 5M15.5 8h.01"),
    SOUND("M4 9.5v5h4l5 4.5V5L8 9.5zM16.5 9a4.5 4.5 0 0 1 0 6M19 6a9 9 0 0 1 0 12"),
    LOOK("M20 3 10 13M9 13a4 4 0 0 0-4 4q0 3-2 4 6 1 8-2a4 4 0 0 0 1-4z"),
    INFO("M12 2.5a9.5 9.5 0 1 0 0 19 9.5 9.5 0 0 0 0-19zM12 11v6M12 7.2h.01"),
    WHEEL_PAUSE("M8.5 5v14M15.5 5v14"),
    WHEEL_SONG("M9 18V5l11-2v13M6.5 15.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM17.5 13.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z"),
    WHEEL_RADIO("M3 9h18v11H3zM7 9l9-5M8 12.2a2.3 2.3 0 1 0 0 4.6 2.3 2.3 0 0 0 0-4.6zM14 13h4M14 16h4"),
    ;

    private val sized = HashMap<Float, Path>()

    /** The icon at its size in pixels. Android 4 would draw a scaled one blurred. */
    fun path(pixels: Float): Path = sized.getOrPut(pixels) {
        // Not into a second path: Android 4.1 takes one that was only made by a transformation for empty.
        svgPath(data).apply { transform(Matrix().apply { setScale(pixels / 24, pixels / 24) }) }
    }
}

/** Draws icons for one view. */
class GlyphPen(private val kit: Kit) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
    }

    /**
     * Draws at a place in pixels; [size] is in units. [stroke] is the line width on the field of 24 × 24.
     * [solid] fills an icon that is made of lines, too, like the star of a saved station.
     */
    fun draw(canvas: Canvas, glyph: Glyph, x: Float, y: Float, size: Float, color: Int, stroke: Float = 1.9f, solid: Boolean = false) {
        val pixels = kit.px(size)
        paint.color = color
        paint.strokeWidth = stroke * pixels / 24
        paint.style = when {
            glyph.filled -> Paint.Style.FILL
            solid -> Paint.Style.FILL_AND_STROKE
            else -> Paint.Style.STROKE
        }
        canvas.save()
        canvas.translate(x, y)
        canvas.drawPath(glyph.path(pixels), paint)
        if (glyph.letters.isNotEmpty()) {
            paint.style = Paint.Style.FILL
            paint.typeface = kit.font(Weight.SEMIBOLD)
            paint.textSize = pixels * 8.5f / 24
            canvas.drawText(glyph.letters, pixels / 2, pixels * 15.8f / 24, paint)
        }
        canvas.restore()
    }
}

/** An icon by itself, in the middle of the view. */
class Icon(private val kit: Kit, glyph: Glyph, private val size: Float, color: Int, private val stroke: Float = 1.9f) : View(kit.context) {
    private val pen = GlyphPen(kit)
    var glyph = glyph
        set(value) { field = value; invalidate() }
    var color = color
        set(value) { field = value; invalidate() }
    var solid = false
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val pixels = kit.px(size)
        pen.draw(canvas, glyph, (width - pixels) / 2, (height - pixels) / 2, size, color, stroke, solid)
    }
}
