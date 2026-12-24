package me.ri3d.welle.radio

import me.ri3d.welle.audio.Player
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.net.OnlineStations
import me.ri3d.welle.net.WebStream

/** What the station says about itself, at the place in time that is heard. */
internal data class Words(val text: RadioText? = null, val slide: Slide? = null)

/** What the feeds and the traffic news work with. */
internal class Desk(
    val prefs: Prefs,
    val player: Player,
    val dial: Dial,
    val web: WebStream,
    val onlineStations: OnlineStations,
    val voice: Voice,
    val allowance: Allowance,
    val loop: Loop,
    /** Lets something happen as one step of the engine. */
    val step: (() -> Unit) -> Unit,
    /** Bytes that came over the network. */
    val loaded: (bytes: Long, forDab: Boolean) -> Unit,
) {
    val lastHeard = LastHeard(prefs)
    var words = Words()

    /** The listener can go back in what was heard. */
    val keeps get() = prefs.goBack > 0

    /** What is heard is sent right now. A few seconds are only the reserve. */
    val isLive get() = player.behind < 10

    /** Milliseconds of sound to collect before it starts. */
    val dabReserve get() = if (prefs.steady) 4000 else DAB_RESERVE_MS
    private val webReserve get() = if (prefs.steady) 6000 else 2500

    /** How much later than usual the antenna is heard, because of a larger reserve. */
    val delayMs get() = (dabReserve - DAB_RESERVE_MS).toLong()

    fun openForDab() = open(dabReserve)

    /** The antenna goes on with the programme that is open, and what is in the memory stays. */
    fun goOnForDab() = player.goOn(dabReserve)
    fun openForWeb() = open(webReserve)

    private fun open(reserveMs: Int): Sink {
        words = Words()
        return player.open(prefs.goBack * 60, reserveMs)
    }

    fun alarm() = Alarm(loop, step)

    private companion object {
        const val DAB_RESERVE_MS = 600
    }
}
