package me.ri3d.welle.radio

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station

/**
 * The station one step [by] (1 or -1) from [from], around the end: among the presets, or, if the listener wants [all] or
 * has fewer than two presets, among all stations of the same kind that can be received.
 */
internal fun neighbour(library: Library, from: Station?, by: Int, all: Boolean): Station? {
    val presets = library.presets.mapNotNull { library[it] }
    val row = if (!all && presets.size > 1) presets
    else library.stations.filter { it.id == from?.id || !it.missing && (from == null || it.source == from.source) }
    if (row.isEmpty()) return null
    val here = row.indexOfFirst { it.id == from?.id }
    return when {
        here >= 0 -> row[(here + by).mod(row.size)]
        by > 0 -> row.first()
        else -> row.last()
    }
}
