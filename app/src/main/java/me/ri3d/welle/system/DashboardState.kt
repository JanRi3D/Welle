package me.ri3d.welle.system

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.Status

/** What the launcher OpenDashboard gets to know. The names are those of its protocol. */
internal data class DashboardState(
    /** "dab" or "web". */
    val source: String,
    val station: String,
    val text: String,
    /** The line to show instead of [text], if there is one. */
    val status: String,
    val playing: Boolean,
    /** "idle", "loading", "playing" or "error". */
    val state: String,
    /** The place in the row that next and previous step through, beginning with 1, or 0. */
    val index: Int,
    val count: Int,
    /** Beginning with 1, or 0 if the station is no preset. */
    val preset: Int,
    /** The address of a picture, or empty. */
    val art: String,
    /** Another number for every picture. */
    val artVersion: Long,
) {
    companion object {
        fun of(state: RadioState, library: Library, stepAll: Boolean, status: String, art: String, artVersion: Long): DashboardState {
            val station = state.station
            val row = row(library, station, stepAll)
            return DashboardState(
                source = if (station?.isWeb == true) "web" else "dab",
                station = station?.name.orEmpty(),
                text = state.text?.text.orEmpty(),
                status = status,
                playing = state.plays,
                state = condition(state),
                index = row.indexOfFirst { it.id == station?.id } + 1,
                count = row.size,
                preset = library.slotOf(station?.id) + 1,
                art = art,
                artVersion = artVersion,
            )
        }

        /** The stations that next and previous step through: see [me.ri3d.welle.radio.Radio.next]. */
        fun row(library: Library, station: Station?, stepAll: Boolean): List<Station> {
            val presets = library.presets.mapNotNull { library[it] }
            if (!stepAll && presets.size > 1) return presets
            return library.stations.filter { it.id == station?.id || !it.missing && (station == null || it.source == station.source) }
        }

        private fun condition(state: RadioState): String = when {
            state.traffic != null -> PLAYING
            state.scan.phase == ScanPhase.RUNNING -> LOADING
            state.lacksAdapter -> if (state.tuner == TunerState.ASKING || state.tuner == TunerState.STARTING) LOADING else ERROR
            else -> when (state.status) {
                Status.NONE, Status.MUTED -> if (state.on) PLAYING else IDLE
                Status.TUNING, Status.GOING_ONLINE, Status.CONNECTING, Status.BUFFERING, Status.RECONNECTING -> LOADING
                Status.NO_SIGNAL, Status.NO_SIGNAL_NO_DATA, Status.NO_ANSWER, Status.UNPLAYABLE, Status.DATA_USED_UP -> ERROR
                Status.PAUSED -> IDLE
            }
        }

        private const val IDLE = "idle"
        private const val LOADING = "loading"
        private const val PLAYING = "playing"
        private const val ERROR = "error"
    }
}
