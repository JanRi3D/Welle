package me.ri3d.welle.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette

/** The logo of a station, or its letters on a coloured tile when it has none. Three letters are set smaller, unless the size is [fixed]. */
class Tile(private val kit: Kit, private val radius: Float, private val letters: Float, private val fixed: Boolean = false) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = kit.font(Weight.SEMIBOLD)
        textAlign = Paint.Align.CENTER
    }
    private val box = RectF()
    private var logo: Bitmap? = null
    private val refresh = { id: String -> if (id == station?.id) load() }

    /** Only an outline around the letters, for stations whose logo was not found. */
    var hollow = 0
        set(value) { field = value; invalidate() }

    var station: Station? = null
        set(value) {
            if (field == value) return
            field = value
            load()
        }

    private fun load() {
        logo = station?.let { kit.logos?.get(it) }
        paint.shader = null
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        kit.logos?.changes?.let {
            // A GridView can attach a cell once more that it never detached.
            it -= refresh
            it += refresh
        }
        load()
    }

    override fun onDetachedFromWindow() {
        kit.logos?.let { it.changes -= refresh }
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        paint.shader = null
    }

    override fun onDraw(canvas: Canvas) {
        val station = station ?: return
        val r = kit.px(radius)
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        val logo = logo
        if (logo != null && hollow == 0) {
            if (paint.shader == null) paint.shader = cover(logo, width, height)
            paint.style = Paint.Style.FILL
            paint.color = -1
            canvas.drawRoundRect(box, r, r, paint)
            return
        }
        paint.shader = null
        if (hollow != 0) {
            val line = kit.px(2f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = line
            paint.color = hollow
            box.inset(line / 2, line / 2)
            canvas.drawRoundRect(box, r, r, paint)
        } else {
            paint.style = Paint.Style.FILL
            paint.color = Monogram.tint(station)
            canvas.drawRoundRect(box, r, r, paint)
        }
        val name = Monogram.of(station)
        text.color = if (hollow != 0) kit.hollowInk else Palette.ON_TINT
        text.textSize = kit.px(if (name.length > 2 && !fixed) letters * SMALLER else letters)
        canvas.drawText(name, width / 2f, (height - text.textSize * 1.2f) / 2 + text.textSize, text)
    }

    companion object {
        /** Three letters are set smaller than one or two. */
        private const val SMALLER = 25f / 36f

        /** Paints a picture so that it fills a box; what does not fit is cut off evenly. */
        fun cover(picture: Bitmap, width: Int, height: Int): Shader {
            val scale = maxOf(width / picture.width.toFloat(), height / picture.height.toFloat())
            return BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((width - picture.width * scale) / 2, (height - picture.height * scale) / 2)
                })
            }
        }
    }
}

/** The one to three letters and the colour that stand for a station without a logo. */
object Monogram {
    private val NUMBER_AT_END = Regex("^(\\D*?)(\\d+)(?:[.,]\\d+)?$")

    /** Names whose usual short form no rule finds. */
    private val KNOWN = mapOf("deutschlandfunk" to "Dlf", "radioeins" to "r1")

    /** Web stations often come with a remark such as "(128k MP3)", which says nothing about the station. */
    private val REMARK = Regex("\\([^)]*\\)|\\[[^\\]]*\\]")

    fun of(station: Station): String = of(station.name)

    fun of(name: String): String {
        val plain = name.replace(REMARK, " ").ifBlank { name }
        KNOWN[plain.trim().lowercase()]?.let { return it }
        val words = plain.split(' ', '-', '_', '/').map { word -> word.filter { it.isLetterOrDigit() || it == '.' || it == ',' }.trim('.', ',') }
            .filter { it.isNotEmpty() }
        val first = words.firstOrNull() ?: return "?"
        // "rbb 88.8" is 88, "rbb24" is 24, but "radio3" is r3 and "Bayern 1" is B1.
        for (word in words) {
            val (letters, digits) = NUMBER_AT_END.find(word)?.destructured ?: continue
            if (digits.length > 1) return digits.take(3)
            return (letters.ifEmpty { if (word === first) "" else first }).take(1) + digits
        }
        if (words.size > 1) return first.take(1) + words[1].take(1)
        if (first.length <= 3 && first.uppercase() == first) return first
        if (first.length > 8 && first.endsWith("radio")) return first.take(1) + "R"
        return first.take(1)
    }

    fun tint(station: Station): Int {
        var hash = 0
        for (c in station.id) hash = hash * 31 + c.code
        return Palette.TINTS[Math.abs(hash % Palette.TINTS.size)]
    }
}
