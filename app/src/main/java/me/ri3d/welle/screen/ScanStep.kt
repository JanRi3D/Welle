package me.ri3d.welle.screen

import me.ri3d.welle.data.Band
import me.ri3d.welle.radio.Notice
import me.ri3d.welle.radio.Radio
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState

/** What the listener sees of a scan. */
enum class ScanStep {
    READY, RUNNING, PAUSED, FOUND, NOTHING;

    companion object {
        fun of(scan: ScanState): ScanStep = when (scan.phase) {
            ScanPhase.READY -> READY
            ScanPhase.RUNNING -> RUNNING
            ScanPhase.PAUSED -> PAUSED
            ScanPhase.DONE -> if (scan.found.isEmpty()) NOTHING else FOUND
        }
    }
}

/** So many places on the dial are done. The channels with an N between the regular ones have no place there. */
val ScanState.placesDone: Int
    get() = if (phase == ScanPhase.DONE) Band.dial.size else Band.channels.take(index).count { it in Band.dial }

/** The places on the dial where stations were found. */
val ScanState.places: Set<Int>
    get() = found.flatMapTo(HashSet()) { station -> station.spots.map { Band.place(it.khz) } } - -1

/**
 * What the radio screen would say about the adapter, or null when it is there. Web radio that may be on
 * at the moment is no help for a scan.
 */
fun RadioState.adapterNotice(): Notice? =
    Notice.of(RadioState(tuner = tuner, searched = searched), hasStations = false, hasWeb = false, wantsWeb = false).takeIf { it != Notice.NO_STATIONS }

/** The listener goes somewhere else. A scan that runs waits, and one that is done is over. */
fun Radio.leaveScan() = when (state.scan.phase) {
    ScanPhase.RUNNING -> pauseScan()
    ScanPhase.DONE -> discardScan()
    ScanPhase.READY, ScanPhase.PAUSED -> Unit
}
