package me.ri3d.welle.net

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink

/** Hands on what comes from a station. The format and the text only when they change, also after an interruption. */
internal class Output(private val sink: Sink) {
    private var format: Format? = null
    private var text: RadioText? = null

    fun frame(format: Format, data: ByteArray) {
        if (format != this.format) {
            this.format = format
            sink.format(format)
        }
        sink.frame(data)
    }

    fun startOver() = sink.startOver()

    fun text(text: RadioText) {
        if (text == this.text) return
        this.text = text
        sink.text(text)
    }
}
