package me.ri3d.welle.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View.MeasureSpec
import me.ri3d.welle.Welle
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Pictures
import me.ri3d.welle.ui.Tile

/** The picture for what is on: the slide of the station, its logo, or its letters. [changed] tells when there is another one. */
internal class Cover(private val welle: Welle, private val changed: () -> Unit) {
    var picture: Bitmap? = null
        private set
    private var station: Station? = null
    private var slide: Slide? = null

    init {
        welle.logos.changes += { id -> if (id == station?.id && slide == null) set(station?.let(::logo)) }
    }

    fun look(state: RadioState) {
        val station = state.traffic ?: state.station
        val slide = state.slide.takeIf { welle.prefs.slideshow && state.traffic == null }
        val same = station?.id == this.station?.id && station?.name == this.station?.name
        if (same && slide == this.slide) return
        this.station = station
        this.slide = slide
        // While the next slide of the same station is read, the one before stays.
        if (!same || slide == null) set(station?.let(::logo))
        if (slide != null) Pictures.read(slide.data, SIDE) { if (this.slide === slide && it != null) set(it) }
    }

    private fun set(new: Bitmap?) {
        picture = new
        changed()
    }

    private fun logo(station: Station): Bitmap = welle.logos[station] ?: letters(station)

    private fun letters(station: Station): Bitmap {
        val tile = Tile(Kit(welle.context, 1f, welle.context.resources), 0f, SIDE * .44f)
        tile.station = station
        val side = MeasureSpec.makeMeasureSpec(SIDE, MeasureSpec.EXACTLY)
        tile.measure(side, side)
        tile.layout(0, 0, SIDE, SIDE)
        return Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888).also { tile.draw(Canvas(it)) }
    }

    companion object {
        /** Pixels. Slides are 320 wide as a rule. */
        const val SIDE = 320

        /** The middle of a picture as a square. */
        fun square(picture: Bitmap, side: Int): Bitmap {
            val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            Canvas(square).drawPaint(Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = Tile.cover(picture, side, side) })
            return square
        }
    }
}
