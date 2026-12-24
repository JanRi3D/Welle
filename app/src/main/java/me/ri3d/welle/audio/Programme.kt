package me.ri3d.welle.audio

import kotlin.math.max
import kotlin.math.min

/**
 * One programme: its tape, and where on it the listener is.
 *
 * Someone who pauses or goes back has a twin who does not. The twin hears what is live and, when nothing more
 * comes, waits for the reserve like everybody else. As far as the twin is ahead, the listener is behind.
 *
 * The main thread gives the orders and the [Deck] tells what is heard; any thread may call.
 */
internal class Programme(
    val tape: Tape,
    keepSeconds: Int,
    reserveUs: Long,
    private val now: () -> Long,
) {
    private var keepUs = keepSeconds * SECOND

    @Volatile
    var reserveUs = reserveUs
        private set

    /** Counts how often another source has gone on with the tape. */
    @Volatile
    var changes = 0
        private set

    /** The time on the tape that is heard, or where the sound will go on. */
    @Volatile
    var placeUs = 0L
        private set

    /** Counts how often [placeUs] became a place to go to instead of the one that is heard. */
    @Volatile
    var jumps = 0
        private set

    @Volatile
    var isPaused = false
        private set

    @Volatile
    var isLive = true
        private set

    private var twinUs = 0L
    private var twinWaits = false
    private var twinSeen = now()

    val behind: Int
        get() = synchronized(this) {
            follow()
            ((twinUs - max(placeUs, tape.oldestUs) + SECOND / 2) / SECOND).toInt().coerceAtLeast(0)
        }

    val kept: Int
        get() = synchronized(this) {
            follow()
            max(behind, (min(keepUs, twinUs - tape.oldestUs) / SECOND).toInt())
        }

    val isFull get() = isPaused && tape.isFullAt(placeUs)

    /** From now on so much can be gone back to. */
    fun keep(seconds: Int) = synchronized(this) {
        val moreUs = seconds * SECOND - keepUs
        keepUs += moreUs
        if (isPaused) tape.limitUs += moreUs
    }

    fun pause() = synchronized(this) {
        if (isPaused) return
        follow()
        isPaused = true
        isLive = false
        // So far [trim] has seen to it. What already waits for the twin comes on top.
        tape.limitUs = keepUs + tape.endUs - twinUs
    }

    fun play() = synchronized(this) {
        if (!isPaused) return
        follow()
        isPaused = false
        tape.limitUs = Long.MAX_VALUE
        if (placeUs < tape.oldestUs) jump(tape.oldestUs)
        // Where nothing is kept there is nothing but live.
        if (keepUs == 0L && twinUs - placeUs >= CLOSE) jump(twinUs)
        joinTwin()
    }

    fun back(seconds: Int) = synchronized(this) {
        follow()
        val target = max(placeUs - seconds * SECOND, max(tape.oldestUs, twinUs - keepUs))
        if (target >= placeUs) return
        isLive = false
        jump(target)
    }

    fun live() = synchronized(this) {
        follow()
        if (isLive) return
        // The twin may have run nearly dry; whoever joins now needs the whole reserve.
        val target = min(twinUs, tape.endUs - reserveUs)
        if (target > placeUs) jump(target)
        twinUs = placeUs
        isLive = !isPaused
    }

    /** From now on somebody else fills the tape, so what is live begins where it ends now. */
    fun changeSource(reserveUs: Long) = synchronized(this) {
        this.reserveUs = reserveUs
        changes++
        twinUs = tape.endUs
        twinSeen = now()
    }

    /** Goes on after an interlude, during which nothing was recorded. */
    fun resume() = synchronized(this) {
        tape.isRecording = true
        twinUs = tape.endUs
        twinSeen = now()
        if (isLive) jump(twinUs)
    }

    /** What is heard now, unless there was a [jump][jumps] since. */
    fun heard(timeUs: Long, jump: Int) = synchronized(this) {
        if (jump != jumps) return
        placeUs = timeUs
        follow()
        if (!isPaused) joinTwin()
    }

    /** Throws away what nobody can go back to. */
    fun trim() = synchronized(this) {
        follow()
        tape.forget(min(placeUs, twinUs - keepUs))
    }

    private fun jump(timeUs: Long) {
        placeUs = timeUs
        jumps++
    }

    private fun joinTwin() {
        if (twinUs - placeUs < CLOSE) isLive = true
    }

    private fun follow() {
        val passedUs = (now() - twinSeen) * 1000
        twinSeen += passedUs / 1000
        if (isLive) {
            twinUs = placeUs
            twinWaits = false
        } else if (twinWaits) {
            twinWaits = tape.endUs - twinUs < reserveUs
        } else {
            twinUs += passedUs
            twinWaits = twinUs >= tape.endUs
        }
        twinUs = twinUs.coerceIn(tape.oldestUs, tape.endUs)
    }

    private companion object {
        const val SECOND = 1_000_000L

        /** So near to live that it makes no difference. */
        const val CLOSE = SECOND / 2
    }
}
