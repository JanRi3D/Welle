package me.ri3d.welle.screen

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Kit

/** The radio screen in miniature, on a field of 300 × 112. A slanted cut parts the colours of the day from those of the night. */
class ThemePreview(private val kit: Kit, private val day: Palette, private val night: Palette = day) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    /** The picture is made once for each size: Android 4 cannot cut along a slanted line while it draws with the graphics chip. */
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        if (w <= 0 || h <= 0) return
        val picture = picture(day, w, h)
        if (night != day) {
            paint.shader = shader(picture(night, w, h))
            Canvas(picture).drawPath(cut(w / WIDE, h / HIGH), paint)
        }
        paint.shader = shader(picture)
    }

    private fun picture(palette: Palette, w: Int, h: Int): Bitmap {
        val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.scale(w / WIDE, h / HIGH)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        fun block(x: Float, y: Float, wide: Float, high: Float, radius: Float, color: Int) {
            ink.color = color
            box.set(x, y, x + wide, y + high)
            canvas.drawRoundRect(box, radius, radius, ink)
        }
        canvas.drawColor(palette.ground)
        block(0f, 0f, 194f, 92f, 0f, palette.sky)
        block(10f, 16f, 96f, 20f, 4f, palette.fg)
        block(10f, 42f, 66f, 7f, 3f, palette.muted)
        block(10f, 62f, 25f, 22f, 6f, palette.well)
        block(39f, 62f, 25f, 22f, 6f, palette.well)
        block(68f, 62f, 87f, 22f, 6f, palette.main)
        block(159f, 62f, 25f, 22f, 6f, palette.well)
        block(203f, 10f, 88f, 74f, 5f, palette.well)
        for (i in 0 until 6) block(10 + i * 47.4f, 97f, 43f, 10f, 3f, palette.well)
        return picture
    }

    private fun cut(x: Float, y: Float) = Path().apply {
        moveTo(170 * x, 0f)
        lineTo(WIDE * x, 0f)
        lineTo(WIDE * x, HIGH * y)
        lineTo(130 * x, HIGH * y)
        close()
    }

    private fun shader(picture: Bitmap) = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)

    override fun onDraw(canvas: Canvas) {
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(box, kit.px(RADIUS), kit.px(RADIUS), paint)
    }

    companion object {
        private const val WIDE = 300f
        private const val HIGH = 112f
        private const val RADIUS = 12f

        /** The height that belongs to a width. */
        fun high(width: Float) = width * HIGH / WIDE
    }
}
