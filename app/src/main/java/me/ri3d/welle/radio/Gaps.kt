package me.ri3d.welle.radio

import me.ri3d.welle.data.Loop

/**
 * How much silence there was lately. Sound makes up for it, but that takes eight times as long. So a signal that comes
 * and goes all the time counts as none before long.
 */
internal class Gaps(private val loop: Loop) {
    private var ms = 0L
    private var isSilent = false
    private var since = loop.now

    /** In milliseconds, [MOST_MS] at most. */
    val lately: Long
        get() {
            val passed = loop.now - since
            return (if (isSilent) ms + passed else ms - passed / 8).coerceIn(0, MOST_MS)
        }

    fun silence() = turn(isSilent = true, lately)

    /** There is sound, or nobody listens. */
    fun sound() = turn(isSilent = false, lately)

    /** As if there had been nothing but silence until now. */
    fun distrust() = turn(isSilent, MOST_MS)

    private fun turn(isSilent: Boolean, ms: Long) {
        this.ms = ms
        this.isSilent = isSilent
        since = loop.now
    }

    companion object {
        const val MOST_MS = 10_000L
    }
}
