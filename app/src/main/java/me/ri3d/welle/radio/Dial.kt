package me.ri3d.welle.radio

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** The tuner, and what it is tuned to. */
internal class Dial(private val tuner: Tuner, private val loop: Loop) {
    private var khz = 0

    val isReady get() = tuner.state == TunerState.READY
    private var goneAt = if (isReady) null else loop.now

    /** For how many milliseconds there has been no adapter that could receive anything. */
    val missingMs get() = goneAt?.let { loop.now - it } ?: 0

    /** False again when the tuner goes away. */
    var isTuned = false
        private set

    /** The tuner has a station to play. When it goes away, it may go on with that by itself later. */
    private var isBusy = false

    /** Reception of the tuned frequency, 0 to 4. */
    var level = 0
        private set

    /** The adapter was looked for since the last [release]. */
    var searched = false
        private set

    fun search() {
        // What was before does not count, as nobody looked for it.
        if (!searched && !isReady) goneAt = loop.now
        searched = true
        tuner.search()
    }

    /** Does nothing while the tuner is not ready. */
    fun tune(station: Station, spot: Spot, sink: Sink) {
        if (!isReady) return lose()
        if (spot.khz != khz) level = 0
        khz = spot.khz
        isTuned = true
        isBusy = true
        tuner.tune(station, spot, sink)
    }

    fun stop() {
        if (isBusy) tuner.stop()
        isBusy = false
        lose()
    }

    fun tunerChanged() {
        if (!isReady) lose()
        goneAt = if (isReady) null else goneAt ?: loop.now
    }

    private fun lose() {
        isTuned = false
        level = 0
        khz = 0
    }

    /** True if there was no signal before. */
    fun signal(level: Int): Boolean {
        if (!isTuned) return false
        val isNew = this.level == 0 && level > 0
        this.level = level.coerceIn(0, 4)
        return isNew
    }

    fun release() {
        lose()
        isBusy = false
        searched = false
        tuner.release()
    }
}
