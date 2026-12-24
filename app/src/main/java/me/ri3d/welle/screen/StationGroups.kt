package me.ri3d.welle.screen

import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.ui.Group
import java.util.IdentityHashMap

/** Which stations belong to a group, and which ones the listener is looking for. [web] is the word for web radio in the search. */
class StationGroups(private val library: Library, private val web: String) {
    /** Stations that come together on one frequency. */
    class Ensemble(val id: Int, val name: String, val khz: Int)

    /** What the search looks at, in its plain form. It needs all of that again for every letter that is typed. */
    private val plain = IdentityHashMap<Station, String>()

    /** The ensembles that carry stations, the lowest frequency first. */
    fun ensembles(): List<Ensemble> = library.stations.flatMap { it.spots }.groupBy { it.ensembleId }.map { (id, spots) ->
        val khz = spots.minOf { it.khz }
        Ensemble(id, spots.map { it.ensemble }.firstOrNull { it.isNotBlank() } ?: Band.channel(khz), khz)
    }.sortedBy { it.khz }

    /** From A to Z, but the presets in the order of their places. */
    fun of(group: Group): List<Station> = when (group) {
        Group.Presets -> library.presets.mapNotNull { library[it] }
        Group.All -> library.stations
        Group.Dab -> library.stations.filter { !it.isWeb }
        Group.Web -> library.stations.filter { it.isWeb }
        is Group.Ensemble -> library.stations.filter { station -> station.spots.any { it.ensembleId == group.id } }
        Group.Songs -> emptyList()
    }

    /** All stations with every word of [typed] in their name or the name of an ensemble, without regard to capitals and accents. */
    fun find(typed: String): List<Station> {
        val words = Station.plain(typed).split(' ').filter { it.isNotEmpty() }
        return library.stations.filter { station ->
            val names = plain.getOrPut(station) { Station.plain((listOf(station.name) + if (station.isWeb) listOf(web) else station.spots.map { it.ensemble }).joinToString(" ")) }
            words.all { it in names }
        }
    }
}

/** Two objects can stand for the same ensemble. */
fun Group.isSame(other: Group?) = this === other || this is Group.Ensemble && other is Group.Ensemble && id == other.id
