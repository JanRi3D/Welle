package me.ri3d.welle.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import me.ri3d.welle.audio.Slide
import java.io.ByteArrayOutputStream

/** The slideshow pictures of the design: quarter circles in six colours. */
object Art {
    private val COLOURS = listOf(
        "#54273B #8F3F4F #C85A4B #F08A4B #FFB868 #FFE0B8", "#143C44 #1F5C60 #2F827E #5AAE9C #9AD6BB #E3F5DC",
        "#4A3312 #6E4C19 #9A6D22 #C99236 #EBBD63 #FBE7B6", "#1F2A55 #33437E #5166A8 #7F95CE #B4C4EA #E8EDFB",
        "#3A2450 #573873 #7D549B #A97EC2 #D0AEDF #F2E2F7", "#1F3D28 #30583A #4B7C51 #77A372 #ABCB9C #E4F1D8",
    ).map { line -> line.split(' ').map(Color::parseColor) }

    private val made = HashMap<Int, Slide>()

    fun slide(index: Int): Slide = made.getOrPut(index) {
        val out = ByteArrayOutputStream()
        draw(index).compress(Bitmap.CompressFormat.PNG, 100, out)
        Slide(out.toByteArray(), 1000L + index)
    }

    private fun draw(index: Int): Bitmap {
        val colours = COLOURS[index]
        val picture = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.scale(3f, 3f)
        canvas.drawColor(colours[0])
        canvas.rotate(if (index % 2 == 1) 180f else 0f, 200f, 150f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 22f
        for ((radius, colour) in listOf(286 to 1, 242 to 2, 198 to 3, 154 to 4, 110 to 3)) {
            paint.color = colours[colour]
            canvas.drawPath(quarter(radius.toFloat(), closed = false), paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = colours[5]
        canvas.drawPath(quarter(66f, closed = true), paint)
        return picture
    }

    private fun quarter(radius: Float, closed: Boolean) = Path().apply {
        if (closed) moveTo(0f, 300f)
        arcTo(RectF(-radius, 300 - radius, radius, 300 + radius), -90f, 90f, !closed)
        if (closed) close()
        transform(Matrix())
    }
}
