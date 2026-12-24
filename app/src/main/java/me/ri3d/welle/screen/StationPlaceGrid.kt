package me.ri3d.welle.screen

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Prefs

/** The places for presets in rows, [width] units wide in all. A row is one page of the radio, or an even part of it where the places would get too narrow. */
class StationPlaceGrid(perPage: Int, val count: Int, private val width: Float) {
    // Twelve presets stand on the right of the radio, in rows of three. Here two rows of six are easier to read.
    private val columns = (if (perPage == 12) listOf(6, 4, 3) else listOf(perPage, perPage / 2)).let { all -> all.firstOrNull { wide(it) >= LEAST } ?: all.last() }

    val rows = (count + columns - 1) / columns

    /** The width of a place. */
    val wide = wide(columns)

    fun x(place: Int) = place % columns * (wide + GAP)

    /** The top of a place when each one is [high] units high. */
    fun y(place: Int, high: Float) = place / columns * (high + GAP)

    /** The height of all rows. */
    fun tall(high: Float) = maxOf(0f, rows * (high + GAP) - GAP)

    private fun wide(columns: Int) = (width - GAP * (columns - 1)) / columns

    companion object {
        const val GAP = 12f
        private const val LEAST = 160f

        /** As many places as the radio shows, and more if there are still presets behind them, so that none is lost from sight. */
        fun count(prefs: Prefs, library: Library) = maxOf(prefs.slots, library.presets.indexOfLast { it != null } + 1)

        /** Where what was at [place] is after a preset was taken out at [from] and put in at [to], see [Library.movePreset]. */
        fun after(place: Int, from: Int, to: Int) = when {
            place == from -> to
            from < place && place <= to -> place - 1
            to <= place && place < from -> place + 1
            else -> place
        }
    }
}
