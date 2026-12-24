package me.ri3d.welle.net

/**
 * Knows how long to wait before the next try, and when to give up. An address that never answered gets three
 * tries. A station that has been heard gets two minutes, because the car may be in a tunnel.
 */
internal class Patience(isFirst: Boolean, now: Long) {
    /** Nothing has been heard from this address yet. */
    var isFirst = isFirst
        private set

    private var lostAt = now
    private var tries = 0

    /**
     * The pause after a try that failed just now, or null to give up. The try began at [began] and there was
     * sound since [heard], if there was any.
     */
    fun pause(began: Long, heard: Long?, now: Long, hasNetwork: Boolean): Long? {
        if (heard != null && (isFirst || now - heard >= GOOD)) {
            isFirst = false
            lostAt = now
            tries = 0
        }
        if (isFirst && !hasNetwork) return PAUSES[0]
        tries++
        val left = lostAt + ENOUGH - now
        if (if (isFirst) tries == TRIES else left <= 0) return null
        // A try that took long was a pause already.
        val pause = began + PAUSES[minOf(tries, PAUSES.size) - 1] - now
        return pause.coerceAtLeast(PAUSES[0]).coerceAtMost(left)
    }

    /** There is a network again, so the next tries have a chance. */
    fun freshNetwork(now: Long) {
        tries = 0
        lostAt = maxOf(lostAt, now - ENOUGH + 30_000)
    }

    private companion object {
        val PAUSES = longArrayOf(1000, 2000, 4000, 8000, 15_000)
        const val TRIES = 3
        const val ENOUGH = 120_000

        /** A connection that lasted that long was a good one. */
        const val GOOD = 10_000
    }
}
