package me.ri3d.welle.radio

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop

/**
 * Judges a frequency by what comes in: the sound has to keep pace with the clock. The tuner fills it from its own
 * thread. With a [player] it only looks at what is on the way there.
 */
internal class Reception(private val loop: Loop, private val player: Sink? = null) : Sink {
    private var frameUs = 0L

    // In microseconds: when the sound began to come without a gap, and until when it lasts.
    private var since = 0L
    private var until = 0L

    private var cameAt = loop.now

    /** For how many milliseconds the sound has been coming without a gap. 0 when there is none right now. */
    val steadyMs: Long
        @Synchronized get() {
            val now = loop.now * 1000
            return if (now > until + GAP_US) 0 else (now - since) / 1000
        }

    /** For how many milliseconds nothing at all has come. */
    val silentMs: Long
        @Synchronized get() = loop.now - cameAt

    override fun format(format: Format) {
        synchronized(this) { frameUs = format.frameUs }
        player?.format(format)
    }

    override fun frame(data: ByteArray) {
        count()
        player?.frame(data)
    }

    @Synchronized
    private fun count() {
        cameAt = loop.now
        val now = cameAt * 1000
        if (now > until + GAP_US) {
            since = now
            until = now
        }
        until += frameUs
    }

    override fun text(text: RadioText) {
        player?.text(text)
    }

    override fun slide(slide: Slide) {
        player?.slide(slide)
    }

    private companion object {
        /** Frames come in groups, so that a short break between them means nothing. */
        const val GAP_US = 500_000L
    }
}
