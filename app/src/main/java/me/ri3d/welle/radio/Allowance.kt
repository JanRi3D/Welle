package me.ri3d.welle.radio

import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.DataMeter

/** What radio over the internet may cost. */
internal class Allowance(private val prefs: Prefs, private val meter: DataMeter) {
    /** The listener knows that the data is used up and wants to listen all the same. */
    private var anyway = false

    val quality get() = if (meter.isOver && prefs.atLimit == AtLimit.LOW) Quality.LOW else prefs.quality

    val isUsedUp get() = meter.isOver && prefs.atLimit == AtLimit.STOP && !anyway

    fun goOn() {
        anyway = true
    }

    fun startOver() {
        anyway = false
    }
}
