package me.ri3d.welle.radio

import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/**
 * Remembers on which frequencies there was something to hear lately, the best guess first. The stations of an ensemble
 * come and go together, so what one of them has taught helps the others, too.
 */
internal class LastHeard(private val prefs: Prefs) {
    private val khz = prefs.heardLately.split(' ').mapNotNullTo(ArrayList()) { it.toIntOrNull() }

    /** Where a station most likely is, or null if it has no frequency at all. */
    fun spot(station: Station): Spot? =
        khz.firstNotNullOfOrNull { good -> station.spots.find { it.khz == good } } ?: station.spots.firstOrNull()

    /** [isBest]: no other frequency is a better guess now. Otherwise those that were good before stay in front of it. */
    fun remember(spot: Spot, isBest: Boolean) {
        if (khz.firstOrNull() == spot.khz || !isBest && spot.khz in khz) return
        khz.remove(spot.khz)
        khz.add(if (isBest) 0 else minOf(khz.size, MOST - 1), spot.khz)
        while (khz.size > MOST) khz.removeAt(khz.lastIndex)
        prefs.heardLately = khz.joinToString(" ")
    }

    private companion object {
        /** More than there are on a long way. */
        const val MOST = 8
    }
}
