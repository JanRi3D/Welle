package me.ri3d.welle.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** A rounded card with a border, for views that are no [Board]. */
class Plate(private val kit: Kit, private val fill: Int, private val border: Int, private val radius: Float, private val borderWidth: Float = 2f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    override fun draw(canvas: Canvas) {
        val r = kit.px(radius)
        box.set(bounds)
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawRoundRect(box, r, r, paint)
        if (border == 0) return
        val line = kit.px(borderWidth)
        box.inset(line / 2, line / 2)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        paint.color = border
        canvas.drawRoundRect(box, r - line / 2, r - line / 2, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
