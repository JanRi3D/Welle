package me.ri3d.welle.screen

import android.graphics.Canvas
import me.ri3d.welle.data.Band
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Kit

/** The DAB band from 5A to 13F: how much of it a scan has behind it, and where it found stations. */
class ScanDial(kit: Kit, palette: Palette, scale: Float) : ScaleView(kit, palette, scale, label = 0f) {
    private var small = FloatArray(0)
    private var tall = FloatArray(0)
    private var stations = FloatArray(0)

    /** The number of small ticks for each place on the dial. */
    private var each = 0

    /** So many places, from the left, are done. */
    var done = 0
        set(value) { if (field != value) { field = value; tallDone = TALL.count { it < value }; invalidate() } }
    private var tallDone = 0

    /** The places that carry stations. */
    var marks: Set<Int> = emptySet()
        set(value) { if (field != value) { field = value; measureMarks(); invalidate() } }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        // On small displays three ticks for each place would run into each other. Of three the second one
        // is in the middle of the place, where the tall ones stand, of two the first one.
        each = if (wide / PLACES < 15) 2 else 3
        val step = wide / (PLACES * each)
        small = ticks(if (each == 3) List(PLACES * 3) { (it + .5f) * step } else List(PLACES * 2 - 1) { (it + 1) * step }, 30f, 50f)
        tall = ticks(TALL.map(::at), 12f, 50f)
        measureMarks()
    }

    private fun measureMarks() {
        stations = ticks(marks.map(::at), 12f, 50f)
    }

    private fun at(place: Int) = (place + .5f) * wide / PLACES

    override fun onDraw(canvas: Canvas) {
        drawTicks(canvas, small, 2.6f, palette.tick)
        drawTicks(canvas, tall, 3.8f, palette.tick)
        drawTicks(canvas, small, 3.4f, palette.main, minOf(done * each * 4, small.size))
        drawTicks(canvas, tall, 4.6f, palette.main, tallDone * 4)
        drawTicks(canvas, stations, 6f, palette.fg)
    }

    private companion object {
        val PLACES = Band.dial.size

        /** The first channel of each number: 5A, 6A and so on. */
        val TALL = Band.dial.indices.filter { Band.dial[it].first.endsWith("A") }
    }
}
