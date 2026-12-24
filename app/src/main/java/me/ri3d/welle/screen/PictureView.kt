package me.ri3d.welle.screen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import me.ri3d.welle.R
import me.ri3d.welle.Welle
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.BackdropPen
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Pictures
import me.ri3d.welle.ui.Tile

/**
 * The picture on the radio screen: the slideshow of the station, what the listener chose to see behind
 * it, or the logo.
 */
class PictureView(kit: Kit, private val palette: Palette, private val block: PictureBlock, private val app: Welle) : Board(kit) {
    private val tile = add(Tile(kit, block.tileRadius, block.letters, fixed = true))
    private val pen = BackdropPen()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private val levels = FloatArray(24)
    private val heard = FloatArray(24)

    private var slide: Slide? = null
    private var picture: Bitmap? = null
    private var own: Bitmap? = null
    private var ownRead = -1
    private var logoOnly = false

    /** The picture the [cover] was made for. */
    private var covered: Bitmap? = null
    private var cover: Shader? = null

    private val nextFrame = Runnable { invalidate() }

    /** False while nobody can see it: nothing moves then. */
    var awake = false
        set(value) {
            field = value
            if (value) invalidate()
        }

    init {
        fill = palette.well
        border = palette.edge
        radius = block.radius
        contentDescription = kit.text(R.string.radio_picture)
    }

    override val drawsItself get() = true

    /** [station] is the one that is heard, for its logo. */
    fun show(slide: Slide?, station: Station?, onlyLogo: Boolean) {
        logoOnly = onlyLogo || !app.prefs.slideshow
        val isSame = station?.id == tile.station?.id
        tile.station = station
        if (slide != this.slide) {
            this.slide = slide
            // The last slide stays until the next one has been read, so that nothing else flashes up in between.
            if (slide == null || !isSame) picture = null
            if (slide != null) load(slide)
        }
        if (app.prefs.backdrop == Backdrop.OWN && ownRead != app.prefs.ownPicture) loadOwn()
        update()
    }

    private fun load(slide: Slide) {
        val side = side()
        last?.let { (id, size, old) -> if (id == slide.id && size >= side) { picture = old; return } }
        Pictures.read(slide.data, side) { read ->
            if (read != null) last = Triple(slide.id, side, read)
            if (this.slide != slide) return@read
            picture = read
            update()
        }
    }

    private fun loadOwn() {
        val number = app.prefs.ownPicture
        val side = side()
        ownRead = number
        lastOwn?.let { (id, size, old) -> if (id == number && size >= side) { own = old; return } }
        Pictures.read(app.ownPicture, side) { read ->
            if (read != null) lastOwn = Triple(number, side, read)
            if (ownRead != number) return@read
            own = read
            update()
        }
    }

    private fun side() = Math.round(kit.px(maxOf(block.area.w, block.area.h)))

    private fun update() {
        val backdrop = app.prefs.backdrop
        val nothingBehind = backdrop == Backdrop.NONE || backdrop == Backdrop.OWN && own == null
        tile.visibility = if (logoOnly || picture == null && nothingBehind) VISIBLE else GONE
        invalidate()
    }

    override fun arrange(w: Float, h: Float) {
        covered = null
        tile.at((w - block.tile) / 2, (h - block.tile) / 2, block.tile, block.tile)
    }

    override fun onDraw(canvas: Canvas) {
        drawPlate(canvas, fill, 0)
        if (!logoOnly) {
            val shown = picture
            if (shown == null || app.prefs.seeThrough > 0) drawBehind(canvas)
            if (shown != null) drawPicture(canvas, shown, 255 * (100 - app.prefs.seeThrough) / 100)
        }
        drawPlate(canvas, 0, border)
    }

    private fun drawBehind(canvas: Canvas) {
        val backdrop = app.prefs.backdrop
        if (backdrop == Backdrop.NONE) return
        if (backdrop == Backdrop.OWN) {
            own?.let { drawPicture(canvas, it, 255) }
            return
        }
        val sounding = listen()
        val edge = kit.px(2f)
        canvas.save()
        canvas.translate(edge, edge)
        pen.draw(canvas, backdrop, levels, width - 2 * edge, height - 2 * edge, palette.fg, SystemClock.uptimeMillis())
        canvas.restore()
        // It is drawn for other reasons, too, and each drawing may order only one next.
        removeCallbacks(nextFrame)
        if (awake) postDelayed(nextFrame, if (sounding || levels.any { it > 0 }) FRAME_MS else WAIT_MS)
    }

    /** Bars jump up with the sound and sink down slowly. */
    private fun listen(): Boolean {
        val sounding = app.radio.spectrum(heard)
        for (i in levels.indices) levels[i] = maxOf(if (sounding) heard[i] else 0f, levels[i] - SINK)
        return sounding
    }

    private fun drawPicture(canvas: Canvas, picture: Bitmap, alpha: Int) {
        val edge = kit.px(1f)
        val frameW = width - 2 * edge
        val frameH = height - 2 * edge
        val fills = maxOf(frameW / picture.width, frameH / picture.height)
        val fits = minOf(frameW / picture.width, frameH / picture.height)
        val r = kit.px(block.radius - 1)
        paint.color = -1
        paint.alpha = alpha
        if (fits / fills >= NEARLY) {
            box.set(edge, edge, width - edge, height - edge)
            if (covered !== picture) {
                covered = picture
                cover = Tile.cover(picture, width, height)
            }
            paint.shader = cover
            canvas.drawRoundRect(box, r, r, paint)
            paint.shader = null
        } else {
            // Much of a square or upright picture would be cut off, so it is shown whole.
            val w = picture.width * fits
            val h = picture.height * fits
            box.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
            canvas.drawBitmap(picture, null, box, paint)
        }
        val prefs = app.prefs
        if (prefs.dimAtNight && app.looks.isNight) {
            paint.color = Color.argb(alpha * (100 - prefs.nightBrightness) / 100, 0, 0, 0)
            if (fits / fills >= NEARLY) canvas.drawRoundRect(box, r, r, paint) else canvas.drawRect(box, paint)
        }
    }

    private companion object {
        const val FRAME_MS = 40L

        /** How often a silent screen looks whether there is sound again. */
        const val WAIT_MS = 500L
        const val SINK = .05f

        /** A picture fills the frame if at least this part of it stays visible. */
        const val NEARLY = .84f

        /** The slide shown last, so that it is there at once when the screen is built again, and the side it was read for: another layout may show it larger. */
        var last: Triple<Long, Int, Bitmap>? = null

        /** The same for the listener's own picture. */
        var lastOwn: Triple<Int, Int, Bitmap>? = null
    }
}
