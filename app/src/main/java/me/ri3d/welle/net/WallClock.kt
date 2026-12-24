package me.ri3d.welle.net

/** 1 December 2026. Welle 2 did not exist before, so an earlier time is wrong. */
private const val WRITTEN = 1_796_083_200_000L

/**
 * Whether a time since 1970 can be right. Car radios start in 1970, or on the day they were built, and know the time
 * only when they get a signal or a network.
 */
internal fun canBeNow(time: Long): Boolean = time >= WRITTEN
