package me.ri3d.welle.demo

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState
import me.ri3d.welle.ui.Place

/** The scan in all its states, also without the adapter, and the questions after the first one. */
val scanBoards: Boards = mapOf(
    "Scan" to { scan(ScanState()) },
    "Scanning" to { scan(ScanState(ScanPhase.RUNNING, index = channelIndex("9A"), percent = 42, found = found())) },
    "ScanPaused" to { scan(ScanState(ScanPhase.PAUSED, index = channelIndex("10B"), percent = 55, found = found())) },
    "ScanDone" to { looks.sky = "day"; scan(done(found(), ScanMode.RENEW)) },
    "ScanNone" to { looks.sky = "dusk"; scan(done(emptyList(), ScanMode.RENEW)) },
    "ScanMany" to { scan(ScanState(ScanPhase.RUNNING, index = channelIndex("12D"), percent = 87, found = many())) },
    "ScanAdded" to { scan(done(many(), ScanMode.ADD, fresh = 12)) },
    "ScanAddedOne" to { scan(done(found().take(1), ScanMode.ADD, fresh = 1)) },
    "ScanAddedNone" to { looks.sky = "dusk"; scan(done(found(), ScanMode.ADD, fresh = 0)) },
    "ScanOver" to { looks.sky = "day"; scan(done(many(), ScanMode.START_OVER, fresh = 100)) },
    "ScanNoAdapter" to { scan(ScanState(), TunerState.NONE) },
    "ScanStarting" to { looks.sky = "dusk"; scan(ScanState(), TunerState.STARTING) },
    "ScanUnplugged" to { scan(ScanState(ScanPhase.PAUSED, index = channelIndex("10B"), percent = 55, found = found()), TunerState.LOST) },
    "StartCar" to { Shot(Place.StartCar()) },
    "StartPlug" to { Shot(Place.StartCar(unplug = true)) },
)

private fun World.scan(state: ScanState, tuner: TunerState = TunerState.READY): Shot {
    radio.set(radio.state.copy(scan = state, tuner = tuner))
    return Shot(Place.Scan())
}

private fun done(found: List<Station>, mode: ScanMode, fresh: Int = 0) =
    ScanState(ScanPhase.DONE, mode, Band.channels.lastIndex, percent = 100, found = found, fresh = fresh)

/** The DAB stations of the design. */
private fun World.found() = list.map { it.station }.filter { !it.isWeb }

/** As many as there are where several countries meet, spread over the band. */
private fun World.many() = List(120) { i ->
    val like = found()[i % 12]
    val khz = Band.dial[i / 12 * 3 + 1].second
    like.copy(id = Station.dabId(0x1000 + i), name = "${like.name} ${i / 12 + 1}", sid = 0x1000 + i, spots = like.spots.map { it.copy(khz = khz) })
}
