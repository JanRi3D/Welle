package me.ri3d.welle.radio

import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import org.json.JSONObject

/** Collects what the tuner finds, and gives it to the library when the scan has reached the end. */
internal class Scan(private val tuner: Tuner, private val library: Library) {
    var state = ScanState()
        private set
    val isRunning get() = state.phase == ScanPhase.RUNNING

    /** The radio played when the scan began, and the listener has not decided anything else since. */
    private var interrupted = false

    /** The library before it took over the result, as long as another mode can still be applied to that. */
    private var before: JSONObject? = null

    fun setMode(mode: ScanMode) {
        if (mode == state.mode) return
        state = state.copy(mode = mode)
        val before = before ?: return
        // A song that was kept in the meantime stays.
        library.read(before.put("songs", library.write().getJSONArray("songs")))
        state = state.copy(fresh = library.merge(state.found, mode))
    }

    fun start(interrupts: Boolean) = run(ScanState(mode = state.mode), interrupts)

    fun goOn(interrupts: Boolean) = run(state, interrupts)

    private fun run(from: ScanState, interrupts: Boolean) {
        if (interrupts) interrupted = true
        before = null
        state = from.copy(phase = ScanPhase.RUNNING)
        tuner.scan(from.index)
    }

    /** Also when the tuner goes away: it would go on by itself when it comes back. */
    fun pause() {
        if (!isRunning) return
        state = state.copy(phase = ScanPhase.PAUSED)
        tuner.stopScan()
    }

    /** Whatever played before the scan no longer matters. */
    fun forgetInterruption() {
        interrupted = false
    }

    /** Forgets everything, and tells whether the radio should play again. */
    fun discard(): Boolean {
        pause()
        before = null
        state = ScanState(mode = state.mode)
        return interrupted.also { interrupted = false }
    }

    // What the tuner tells. After a pause it may still be on its way, and is too late.

    fun reached(index: Int) {
        if (isRunning) state = state.copy(index = index, percent = index * 100 / Band.channels.size)
    }

    fun found(station: Station) {
        if (!isRunning) return
        val isNew = state.found.none { it.id == station.id }
        state = state.copy(found = if (isNew) state.found + station else state.found.map { if (it.id == station.id) it.and(station.spots) else it })
    }

    /** A second ensemble has it, too. */
    private fun Station.and(more: List<Spot>) = copy(spots = spots + more.filter { new -> spots.none { it.khz == new.khz } })

    /** Tells whether the radio should play again. */
    fun done(): Boolean {
        if (!isRunning) return false
        if (state.found.isNotEmpty()) before = library.write()
        val fresh = if (state.found.isEmpty()) 0 else library.merge(state.found, state.mode)
        state = state.copy(phase = ScanPhase.DONE, index = Band.channels.lastIndex, percent = 100, fresh = fresh)
        return interrupted.also { interrupted = false }
    }
}
