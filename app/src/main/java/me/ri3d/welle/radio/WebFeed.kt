package me.ri3d.welle.radio

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.WebStream

/**
 * Plays an address on the internet, for a web station or in place of a DAB station without a signal.
 *
 * When it does not answer, a web station is tried again every minute. For a DAB station [gaveUp] is called instead, but
 * not before the memory has run out of sound.
 */
internal class WebFeed(
    private val desk: Desk,
    private val url: String,
    /** Nothing is loaded before that, because the listener may only be passing by. */
    private val waitMs: Long = 0,
    private val gaveUp: (() -> Unit)? = null,
) : Feed {
    private enum class Line { CONNECTING, OPEN, LOST, DEAD }

    private lateinit var sink: Sink
    private lateinit var quality: Quality

    /** Listens to the connection that counts. Null while there is none. */
    private var ear: Ear? = null
    private var line = Line.CONNECTING
    private var sounds = false
    private var paused = false

    /** The player has given up on what it got so far. */
    private var spoilt = false

    /** That was the last that came of the stream. */
    private var isUnplayable = false

    /** Rings when it is time to connect, or when a connection has shown no sign of life for too long. */
    private val patience = desk.alarm()

    override val status
        get() = when {
            sounds -> Status.NONE
            line == Line.CONNECTING -> Status.CONNECTING
            line == Line.OPEN -> Status.BUFFERING
            line == Line.LOST -> Status.RECONNECTING
            else -> if (isUnplayable) Status.UNPLAYABLE else Status.NO_ANSWER
        }

    override var percent = 0
        private set
    override var stream = ""
        private set
    override var isHeld = false
        private set
    override val spot get() = null
    override val isWeb get() = true

    override fun open() {
        sink = desk.openForWeb()
        if (waitMs > 0) patience.set(waitMs) { connect() } else connect()
    }

    private fun connect() {
        if (spoilt) sink = desk.openForWeb()
        spoilt = false
        val new = Ear()
        ear = new
        quality = desk.allowance.quality
        desk.web.open(url, quality, sink, new)
        waitForLife()
    }

    private fun waitForLife() {
        if (sounds || paused || isHeld) return patience.stop()
        // A connection that broke is being restored, which may take until the end of a long tunnel.
        patience.set(if (line == Line.LOST) TUNNEL_MS else RETRY_MS) { if (gaveUp == null) connect() else end() }
    }

    override fun pause() {
        paused = true
        if (ear == null && line == Line.CONNECTING) connect() else patience.stop()
    }

    override fun resume() {
        paused = false
        again()
        if (ear != null) waitForLife()
    }

    override fun again() {
        if (!isHeld && line != Line.DEAD) return
        line = Line.CONNECTING
        isUnplayable = false
        val waits = isHeld && ear != null
        isHeld = false
        if (waits) desk.web.hold = false else connect()
        waitForLife()
    }

    override fun networkCame() {
        if (line == Line.DEAD && ear == null && !paused) connect()
    }

    override fun hold() {
        if (isHeld) return
        isHeld = true
        patience.stop()
        if (ear != null) desk.web.hold = true
    }

    override fun close() {
        patience.stop()
        if (ear != null) {
            desk.web.close()
            if (isHeld) desk.web.hold = false
        }
        ear = null
        isHeld = false
    }

    private fun end() {
        close()
        line = Line.DEAD
        when {
            paused -> Unit
            sounds || gaveUp == null -> patience.set(RETRY_MS) { connect() }
            else -> gaveUp.invoke()
        }
    }

    override fun sounding(on: Boolean) {
        sounds = on
        if (on) isUnplayable = false
        percent = 0
        if (ear != null) waitForLife() else if (!on && line == Line.DEAD && !paused) gaveUp?.invoke()
    }

    override fun filling(percent: Int) {
        if (ear == null) return
        this.percent = percent.coerceIn(0, 99)
        // The player also says that nothing has come yet.
        if (percent > 0 && line != Line.LOST) line = Line.OPEN
        waitForLife()
    }

    override fun undecodable() {
        // The device may only have been busy with something else.
        val waitMs = if (isUnplayable) RETRY_MS else SOON_MS
        sounds = false
        spoilt = true
        isUnplayable = true
        end()
        if (gaveUp == null && !paused) patience.set(waitMs) { connect() }
    }

    private inner class Ear : WebStream.Listener {
        private fun hears(what: () -> Unit) = desk.step { if (ear === this) what() }

        override fun connected(info: StreamInfo) = hears {
            line = Line.OPEN
            stream = info.toString()
            waitForLife()
        }

        override fun lost() = hears {
            line = Line.LOST
            waitForLife()
        }

        override fun failed() = hears { end() }

        override fun loaded(bytes: Long) {
            // What an old connection still loaded was loaded all the same.
            desk.step { desk.loaded(bytes, gaveUp != null) }
            hears { if (quality != desk.allowance.quality && !isHeld) connect() }
        }
    }

    private companion object {
        const val SOON_MS = 5_000L
        const val RETRY_MS = 60_000L
        const val TUNNEL_MS = 300_000L
    }
}
