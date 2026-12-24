package me.ri3d.welle.radio

import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** Finds a DAB station on one of its frequencies. */
internal class Antenna(private val desk: Desk, var station: Station) {
    private lateinit var reception: Reception

    /** Where the station most likely is. */
    val best get() = desk.lastHeard.spot(station)

    var spot: Spot? = best
        private set

    /** The station did not come in where it most likely is. */
    val isElsewhere get() = spot?.khz != best?.khz
    private var turnedAt = desk.loop.now

    /** For how many milliseconds the tuner has been where it is. */
    val stayedMs get() = desk.loop.now - turnedAt

    /** The tuner hears something there. With a weak signal it takes a while to find out what it is. */
    val isPromising get() = desk.dial.level > 0 && stayedMs < LONGEST_MS

    private val others get() = station.spots.filter { it.khz != best?.khz }

    /** The listener wants the station to be followed to other frequencies, and there are some. */
    val hasOthers get() = desk.prefs.follow && others.isNotEmpty()

    private val turn = desk.alarm()

    /** The other frequencies are tried, or will be before long. */
    val isSearching get() = turn.isSet

    /** It waits on the best frequency for the next round. */
    private var isWaiting = false

    /** There is nothing else to hear meanwhile, so there is no time for long waits. */
    var isUrgent = false
        set(value) {
            field = value
            // A round that is under way goes on.
            if (value && (isWaiting || !isSearching)) searchLater()
        }

    /** From now on [reception] judges what comes in. */
    fun tune(reception: Reception, spot: Spot? = best) {
        this.reception = reception
        turn.stop()
        turnTo(spot)
    }

    /** The same without a change of the frequency. A search goes on, too. */
    fun handOver(reception: Reception) {
        this.reception = reception
        tune()
    }

    private fun turnTo(spot: Spot?) {
        this.spot = spot
        turnedAt = desk.loop.now
        tune()
    }

    private fun tune() = spot?.let { desk.dial.tune(station, it, reception) } ?: desk.dial.stop()

    /** This is the right frequency. */
    fun works() {
        turn.stop()
        // The best one was tried before any other.
        spot?.let { desk.lastHeard.remember(it, isBest = isElsewhere || desk.dial.level >= 2) }
    }

    /** Ends a search on the best frequency. */
    fun rest() {
        turn.stop()
        if (isElsewhere) turnTo(best)
    }

    /** Ends a search where it is. */
    fun stop() = turn.stop()

    /** Tries the other frequencies in turn, [stayMs] each, then waits on the best one for a while and starts over. */
    fun search(stayMs: Long = TRY_MS) {
        isWaiting = false
        if (!hasOthers || !desk.dial.isTuned) return rest()
        val round = others.iterator()
        fun goOn() {
            if (round.hasNext()) {
                turnTo(round.next())
                stay(stayMs) { goOn() }
            } else {
                turnTo(best)
                searchLater(stayMs)
            }
        }
        goOn()
    }

    /** Like [search], but it begins with the wait. */
    fun searchLater(stayMs: Long = TRY_MS) {
        isWaiting = true
        stay(if (isUrgent) SOON_MS else WAIT_MS) { search(stayMs) }
    }

    /** Goes on after so long, or later if something good seems to come in. Then the sound has to last until the next look. */
    private fun stay(ms: Long, soundMs: Long = 1, then: () -> Unit) {
        turn.set(ms) {
            val steadyMs = reception.steadyMs
            // There may be better ones than a weak one that is just good enough.
            val isGood = steadyMs >= soundMs && (steadyMs <= LONGEST_MS || desk.dial.level >= 2)
            if (isPromising || isGood) stay(MORE_MS, MORE_MS, then) else then()
        }
    }

    companion object {
        /** After so long it is clear whether there is any signal. */
        const val TRY_MS = 4_000L

        /** With a signal the station has so much time to be heard. It may be the signal of others. */
        private const val LONGEST_MS = 12_000L
        private const val MORE_MS = 3_000L
        private const val SOON_MS = 2_000L
        private const val WAIT_MS = 10_000L
    }
}
