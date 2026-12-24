package me.ri3d.welle.net

import me.ri3d.welle.data.Changes

/** What radio over the internet used in a month, in bytes: web radio, and DAB stations while they had no signal. */
data class Usage(val web: Long = 0, val dab: Long = 0) {
    val total get() = web + dab
}

/** Counts the data. A month begins on the day the listener set. For the main thread. */
interface DataMeter {
    val month: Usage
    val lastMonth: Usage

    /** The first moment of the current month, for its name. */
    val since: Long
    val changes: Changes<Usage>

    fun add(bytes: Long, forDab: Boolean)

    /** The listener set a limit and it is reached. */
    val isOver: Boolean
}
