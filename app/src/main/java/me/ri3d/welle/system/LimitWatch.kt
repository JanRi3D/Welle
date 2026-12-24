package me.ri3d.welle.system

import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.net.DataMeter

/** Notices the moment when the mobile data of the month reaches the limit, to [tell] the listener. If the radio stops then, it says so itself. */
internal class LimitWatch(
    private val prefs: Prefs,
    private val meter: DataMeter,
    /** Not every version of Android lets an app speak while it is not on the screen. */
    private val mayTell: () -> Boolean,
    private val tell: () -> Unit,
) {
    private var wasOver = meter.isOver
    private var isUntold = false

    init {
        meter.changes += { look() }
    }

    fun look() {
        val isOver = meter.isOver
        if (isOver != wasOver) isUntold = isOver && prefs.atLimit != AtLimit.STOP
        wasOver = isOver
        if (!isUntold || !mayTell()) return
        isUntold = false
        tell()
    }
}
