package me.ri3d.welle.audio

import kotlin.math.max
import kotlin.math.min

/**
 * Watches how much live sound is waiting. The clock of the station and that of this device are never quite
 * the same, so over hours the sound would run dry or come later and later.
 *
 * Sound arrives in portions. What counts is therefore the least that waited during a while.
 */
internal class Drift {
    /** 1 to play faster, -1 to play slower, 0 for the true speed. */
    var turn = 0
        private set

    /** Far too much is waiting; this much of it should go. */
    var excessUs = 0L
        private set

    private var usualUs = UNKNOWN

    /** How many whiles have told what is usual. */
    private var whiles = 0
    private var leastUs = Long.MAX_VALUE

    /** When the while began that is watched. */
    private var from = UNKNOWN

    /** The sound starts live. However much is waiting after a moment is right from then on. */
    fun start(now: Long) {
        usualUs = UNKNOWN
        whiles = 0
        settle(now)
    }

    /** The listener returned to live, or part of what waited was left out. */
    fun settle(now: Long) {
        turn = 0
        excessUs = 0
        leastUs = Long.MAX_VALUE
        // Web stations send a burst at the start, which has to be over first.
        from = now + SETTLE
    }

    /** Tells how much is waiting while the radio is live. */
    fun see(now: Long, waitingUs: Long) {
        if (from == UNKNOWN) start(now)
        if (now < from) return
        leastUs = min(leastUs, waitingUs)
        // Nothing comes at the moment, so all of it is needed.
        if (leastUs < usualUs + excessUs - MORE) excessUs = 0
        if (now < from + WHILE) return
        // A hole in the network that nobody has heard leaves too little in one of them.
        if (whiles < 3) {
            whiles++
            usualUs = max(usualUs, leastUs)
        }
        val offUs = leastUs - usualUs
        excessUs = if (offUs > max(FAR, usualUs)) offUs else 0
        turn = when {
            excessUs > 0 -> 0
            offUs > MORE -> 1
            offUs < -max(LESS, usualUs / 8) -> -1
            // Once begun, it goes on until all is as usual.
            offUs * turn > 0 -> turn
            else -> 0
        }
        leastUs = Long.MAX_VALUE
        from = now
    }

    private companion object {
        const val UNKNOWN = -1L

        // Milliseconds.
        const val SETTLE = 20_000L
        const val WHILE = 30_000L

        // Microseconds of sound.
        const val FAR = 5_000_000L
        const val MORE = 1_000_000L
        const val LESS = 150_000L
    }
}
