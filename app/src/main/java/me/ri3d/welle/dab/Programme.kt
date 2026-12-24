package me.ri3d.welle.dab

import android.util.Log
import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide

/**
 * What one station sends, on its way from the threads of the library to the sink.
 *
 * The sink can be exchanged while the station plays on, as the library does not start a station twice.
 */
internal class Programme {
    private var sink: Sink? = null
    private var sinkIsNew = false
    private var format: Format? = null
    private var text: RadioText? = null
    private var slide: Slide? = null

    /** Counts what is heard, so that one can see whether anything comes at all. */
    @Volatile
    var frames = 0
        private set

    /** Once this has returned, the sink before gets nothing more. The new one, if any, first gets what it has missed. */
    @Synchronized
    fun playTo(sink: Sink?) {
        this.sink = sink
        sinkIsNew = true
    }

    /** [type] is 63 for DAB+ and 0 for DAB (ETSI TS 101 756, table 2a). */
    @Synchronized
    fun format(type: Int, channels: Int, rate: Int, sbr: Boolean, ps: Boolean) {
        val codec = when (type) {
            63 -> Codec.AAC_960
            0 -> Codec.MP2
            else -> return
        }
        val format = Format(codec, rate, channels, sbr, ps)
        if (format == this.format) return
        pass { it.format(format) }
        this.format = format
    }

    @Synchronized
    fun frame(data: ByteArray) {
        if (format == null) return
        frames++
        pass { it.frame(data) }
    }

    /** Stations repeat their text and their slides all the time; the sink gets them once. */
    @Synchronized
    fun text(text: RadioText) {
        if (text == this.text) return
        pass { it.text(text) }
        this.text = text
    }

    @Synchronized
    fun slide(slide: Slide) {
        if (slide == this.slide) return
        pass { it.slide(slide) }
        this.slide = slide
    }

    private inline fun pass(send: (Sink) -> Unit) {
        val sink = sink ?: return
        try {
            if (sinkIsNew) {
                sinkIsNew = false
                format?.let(sink::format)
                text?.let(sink::text)
                slide?.let(sink::slide)
            }
            send(sink)
        } catch (e: Exception) {
            Log.w("Welle", "DAB sink: $e")
        }
    }
}
