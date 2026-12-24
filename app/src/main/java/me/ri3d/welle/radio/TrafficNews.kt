package me.ri3d.welle.radio

import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** Plays the traffic news of a station in the same ensemble, and returns when they end or bring nothing. */
internal class TrafficNews(
    private val desk: Desk,
    /** The programme goes on. */
    private val over: () -> Unit,
) {
    /** The station whose news are on. */
    var station: Station? = null
        private set
    val isOn get() = station != null

    private var sid = 0
    private var before = Words()
    private var reserveMs = 0
    private var delayMs = 0L
    private var isHeard = false

    /** The station has ended them. What is heard is still a little behind. */
    private var areOver = false
    private val patience = desk.alarm()
    private val limit = desk.alarm()

    /**
     * News that the listener has left or heard already, by station. They are not followed until this time, as the tuner
     * may never tell their end when it is tuned elsewhere.
     */
    private val done = HashMap<Int, Long>()

    /** Until then no news are followed at all. */
    private var calmUntil = 0L

    fun mayBegin(sid: Int): Boolean {
        val now = desk.loop.now
        return !isOn && now >= calmUntil && now >= (done[sid] ?: 0)
    }

    /** Nobody needs to be led to these news, or not again. */
    fun ignore(sid: Int) {
        done[sid] = desk.loop.now + LONGEST_MS
    }

    fun begin(station: Station, sid: Int, spot: Spot) {
        this.station = station
        this.sid = sid
        before = desk.words
        desk.words = Words()
        reserveMs = desk.dabReserve
        delayMs = desk.delayMs
        isHeard = false
        areOver = false
        desk.dial.tune(station, spot, desk.player.interlude(reserveMs))
        patience.set(FIRST_SOUND_MS + delayMs) { giveUp() }
        limit.set(LONGEST_MS) { leave() }
    }

    fun sounding(on: Boolean) {
        if (on) patience.stop() else if (isHeard) patience.set(GAP_MS + delayMs) { giveUp() }
        isHeard = isHeard || on
    }

    /** Nothing can be heard of them. Others would hardly be better. */
    private fun giveUp() {
        stayCalm()
        leave()
    }

    /** A signal that comes and goes must not make the radio jump to and fro. */
    private fun stayCalm() {
        calmUntil = desk.loop.now + CALM_MS
    }

    /** The station says that its news are over. */
    fun ended(sid: Int) {
        done -= sid
        if (!isOn || areOver || sid != this.sid) return
        areOver = true
        if (isHeard) return limit.set(reserveMs.toLong()) { end() }
        stayCalm()
        end()
    }

    /** Back to the programme, whether the news go on or not. */
    fun leave() {
        if (!isOn) return
        remember()
        end()
    }

    /** Nobody wants the programme back either. */
    fun drop() {
        if (!isOn) return
        remember()
        forget()
    }

    private fun remember() {
        if (!areOver) ignore(sid)
    }

    private fun forget() {
        patience.stop()
        limit.stop()
        station = null
    }

    private fun end() {
        forget()
        desk.words = before
        desk.player.endInterlude()
        over()
    }

    private companion object {
        const val FIRST_SOUND_MS = 6_000L
        const val GAP_MS = 2_000L
        const val LONGEST_MS = 600_000L
        const val CALM_MS = 30_000L
    }
}
