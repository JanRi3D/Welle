package me.ri3d.welle.system

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.RadioState

/** What to do now that the car may have been started. */
internal data class StartPlan(
    /** The adapter may have come. */
    val search: Boolean = false,
    val play: Boolean = false,
    val show: Boolean = false,
)

/**
 * Tells the start of the car from everything that looks like it. There can be several signs of one start: the adapter gets
 * power, the car radio has booted, and when the engine starts the adapter loses its power once more. A loose plug looks the
 * same, and that must not bring Welle to the front.
 */
internal class CarStart(private val prefs: Prefs, private val loop: Loop) {
    /** When Welle came up, by a sign or by hand, or when the adapter lost its power. A sign soon after that is no start. */
    private var lastEvent: Long? = null
    private var wasUp = false
    private var hasAdapter = false

    fun look(state: RadioState, visible: Boolean) {
        val isUp = state.on || visible
        if (isUp && !wasUp) lastEvent = loop.now
        if (hasAdapter && state.tuner == TunerState.LOST) unplugged()
        wasUp = isUp
        hasAdapter = state.tuner == TunerState.READY
    }

    fun unplugged() {
        lastEvent = loop.now
    }

    /** [inUse]: the radio plays, or is paused and may go on. */
    fun plan(on: Boolean, inUse: Boolean, visible: Boolean): StartPlan {
        val last = lastEvent
        val isOld = hasAdapter || last != null && loop.now - last < SAME_START_MS
        return when {
            on || visible -> StartPlan(search = true)
            isOld || !prefs.startWithCar -> StartPlan(search = inUse)
            else -> StartPlan(play = !prefs.paused, show = prefs.showAtStart)
        }
    }

    private companion object {
        /** Slow car radios need minutes until they say that they have booted. */
        const val SAME_START_MS = 5 * 60_000L
    }
}
