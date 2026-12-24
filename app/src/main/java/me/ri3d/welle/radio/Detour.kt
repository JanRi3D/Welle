package me.ri3d.welle.radio

/**
 * The way over the internet while the antenna does not receive a DAB station, and back. Meanwhile the tuner goes on
 * listening to the station, only to judge the reception.
 */
internal class Detour(
    private val desk: Desk,
    private val antenna: Antenna,
    /** Whether the antenna alone is not good enough. */
    private val isNeeded: () -> Boolean,
    /** That was not so, or not yet, when the internet was to be asked. */
    private val spared: () -> Unit,
    /** Whether the antenna is any use when the reception is good. */
    private val mayReturn: () -> Boolean,
    /** The stream is being opened, and fills the player from now on. */
    private val begins: () -> Unit,
    /** The antenna receives the station again. */
    private val over: () -> Unit,
    /** The internet does not help either. */
    private val blocked: () -> Unit,
) {
    /** Plays the station's stream. Null while the station is not on the detour. */
    var feed: WebFeed? = null
        private set

    /** The stream could be heard. */
    var isHeard = false
        private set

    /** The listener wants it, and the data for it is not used up. */
    val isAllowed get() = desk.prefs.online && !desk.allowance.isUsedUp

    private val question = desk.alarm()

    /** Stands for the last question. Null while there was none. */
    private var asked: Any? = null

    /** Before long it is known whether there is a stream. */
    var isAsking = false
        private set
    private val reception = Reception(desk.loop)
    private val judgement = desk.alarm()

    /** As long as the internet plays well, there is no return before that. */
    private var stayUntil = 0L
    private var silentSince = 0L
    private var distrustUntil = 0L

    /** The internet has not disappointed lately. */
    val isReliable get() = desk.loop.now >= distrustUntil
    private var paused = false

    /** Looks for the station's stream at a [time], if it is not about to do so anyway, and then every minute. */
    fun askAt(time: Long) {
        if (question.isSet) return
        isAsking = isAllowed
        question.set(maxOf(0, time - desk.loop.now)) { ask() }
    }

    private fun ask() {
        if (!isNeeded()) {
            forget()
            return spared()
        }
        // Nobody would hear it now, but the other app or the phone call may be through any moment.
        if (desk.voice.isSilenced) return question.set(JUDGE_MS) { ask() }
        val mine = askAgain()
        isAsking = isAllowed
        if (!isAllowed) return
        desk.onlineStations.address(antenna.station) { address ->
            desk.step {
                if (asked !== mine) return@step
                isAsking = false
                // That may have taken a while.
                if (address != null && isAllowed && isNeeded()) go(address)
            }
        }
    }

    private fun askAgain(): Any {
        question.set(ASK_AGAIN_MS) { ask() }
        return Any().also { asked = it }
    }

    fun networkCame() {
        distrustUntil = 0
        val feed = feed
        if (feed != null) feed.networkCame() else if (asked != null) ask()
    }

    /** There is no need for a detour, or nobody listens. */
    fun forget() {
        question.stop()
        asked = null
        isAsking = false
    }

    private fun go(address: String) {
        forget()
        begins()
        silentSince = desk.loop.now
        feed = WebFeed(desk, address, gaveUp = ::disappoint).also { it.open() }
        antenna.handOver(reception)
        if (!antenna.isSearching) antenna.searchLater()
        judge()
    }

    /** Tunes the tuner to the station without playing it. */
    fun listenAside() {
        antenna.tune(reception)
        // The best frequency may never come back, when the way leads into another region.
        antenna.searchLater()
        // By then the frequency before says nothing any more.
        judgement.set(JUDGE_MS) { judge() }
    }

    private fun judge() {
        // What was not loaded would be missing in the middle.
        if (mayReturn() && feed?.isHeld == false && isGood()) {
            antenna.works()
            close()
            over()
        } else {
            judgement.set(JUDGE_MS) { judge() }
        }
    }

    private fun isGood(): Boolean {
        val steadyMs = reception.steadyMs
        val now = desk.loop.now
        if (paused || feed?.status == Status.NONE) return now >= stayUntil && steadyMs >= STEADY_MS && desk.dial.level >= 2
        // Without sound from the internet there is little to lose by an early return, and nothing at all after a while.
        if (now - silentSince < LONG_MS) return steadyMs >= if (now >= stayUntil || isHeard) SOON_MS else STEADY_MS
        distrustUntil = now + DISTRUST_MS
        return steadyMs > 0
    }

    /** The antenna has lost the station too often. */
    fun stayFor(ms: Long) {
        stayUntil = desk.loop.now + ms
    }

    fun sounding(on: Boolean) {
        feed?.sounding(on)
        if (feed == null) return
        antenna.isUrgent = !on
        if (on) {
            isHeard = true
            distrustUntil = 0
        } else {
            silentSince = desk.loop.now
        }
    }

    fun pause() {
        paused = true
        feed?.pause()
    }

    fun resume() {
        paused = false
        silentSince = desk.loop.now
        feed?.resume()
        // A frequency that brings the station right now is not left for the one that was best.
        if (reception.steadyMs > 0) judge() else listenAside()
    }

    private fun disappoint() {
        distrustUntil = desk.loop.now + DISTRUST_MS
        end()
    }

    /** Leaves the internet although the antenna receives nothing. */
    fun end() {
        close()
        askAgain()
        blocked()
    }

    fun close() {
        forget()
        judgement.stop()
        feed?.close()
        feed = null
        isHeard = false
        // The next one begins with sound.
        paused = false
        antenna.isUrgent = false
    }

    private companion object {
        const val ASK_AGAIN_MS = 60_000L
        const val DISTRUST_MS = 600_000L
        const val JUDGE_MS = 1_000L

        // How long the sound from the antenna has to last.
        const val STEADY_MS = 10_000L
        const val SOON_MS = 2_000L

        /** After so much silence any sound is welcome. */
        const val LONG_MS = 10_000L
    }
}
