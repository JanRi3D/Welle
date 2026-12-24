package me.ri3d.welle.system

import android.os.Build
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Loop
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.Status

/** How long the radio may stay as it is while Welle is not on the screen. */
internal enum class Patience(val ms: Long) {
    /** It plays or scans. */
    ENDLESS(Long.MAX_VALUE),

    /** It is silent, but goes on by itself: after a tunnel, after a phone call, or when there are traffic news. */
    LONG(2 * 60 * 60_000L),

    /** It waits for the listener, who may want to go on from the same place, or for an adapter. */
    SHORT(15 * 60_000L),

    /** It is closed. One thing often follows another, so that is not taken for the last word. */
    MOMENT(3_000L);

    companion object {
        /** [awaitsNews]: the listener wants to hear traffic news during a pause, too. */
        fun of(state: RadioState, awaitsNews: Boolean) = state.run {
            when {
                isActive && (!on || status == Status.NONE) -> ENDLESS
                lacksAdapter -> SHORT
                on -> LONG
                status == Status.PAUSED && awaitsNews && tuner == TunerState.READY && station?.isWeb == false -> LONG
                kept > 0 || status == Status.DATA_USED_UP || status == Status.PAUSED && !isClosed -> SHORT
                else -> MOMENT
            }
        }
    }
}

/** Something is on that can be paused: the station, or traffic news during its pause. */
internal val RadioState.plays get() = on || traffic != null

/** No other app has the sound. */
internal val RadioState.isHeard get() = plays && status != Status.MUTED

/** The radio does something that must not end only because another app is on the screen. */
internal val RadioState.isActive get() = plays || scan.phase == ScanPhase.RUNNING

/** Nothing is kept and the adapter is free. If that happened during a pause, the status is still that of a pause. */
private val RadioState.isClosed get() = !on && kept == 0 && behind == 0 && tuner == TunerState.NONE && !searched

/**
 * Decides how long the radio is in use, so that Welle has to be kept alive for it. When it has been silent for long and nobody
 * looks at it, it is time to [leave] it: then the adapter is free and the car radio can sleep.
 */
internal class SleepTimer(
    private val loop: Loop,
    /** Newer versions of Android freeze an app ten minutes after its pause began, with the adapter still in its hands. */
    private val longestPause: Long = if (Build.VERSION.SDK_INT >= 35) 9 * 60_000L else Long.MAX_VALUE,
    /** The radio is not in use any more. While Welle is on the screen it stays ready all the same. */
    private val leave: (ready: Boolean) -> Unit,
) {
    /** From the moment the radio does something until it has been silent for too long. */
    var isInUse = false
        private set

    private var patience: Patience? = Patience.MOMENT
    private var visible = false
    private var pausedAt: Long? = null
    private var stop: () -> Unit = {}

    fun look(state: RadioState, visible: Boolean, awaitsNews: Boolean) {
        if (state.isActive) isInUse = true
        val now = if (isInUse) Patience.of(state, awaitsNews) else Patience.MOMENT
        val since = if (state.isActive) null else pausedAt ?: loop.now
        if (now == patience && visible == this.visible && since == pausedAt) return
        pausedAt = since
        patience = now
        this.visible = visible
        stop()
        // Whoever looks at a paused radio can go on from the same place, however long that takes.
        stop = if (now == Patience.ENDLESS || visible && now != Patience.MOMENT) ({}) else loop.later(minOf(now.ms, restOfPause()), ::end)
    }

    /** Counts anew at the next [look], even if nothing has changed. */
    fun startOver() {
        patience = null
    }

    private fun restOfPause() = pausedAt?.let { maxOf(longestPause - (loop.now - it), Patience.MOMENT.ms) } ?: Long.MAX_VALUE

    private fun end() {
        stop = {}
        patience = Patience.MOMENT
        isInUse = false
        leave(visible)
    }
}
