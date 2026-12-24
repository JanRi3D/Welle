package me.ri3d.welle.radio

import me.ri3d.welle.data.Station

/**
 * Plays a DAB station from the antenna. Where there is no signal it tries the station's other frequencies and then the
 * [Detour] over the internet.
 */
internal class DabFeed(private val desk: Desk, station: Station) : Feed {
    private enum class Air {
        TUNING,
        SOUNDING,

        /** The sound stopped a moment ago. */
        GAP,

        /** Traffic news have the tuner. */
        LENT,

        /** After them the sound has to come back, but as long as that goes well nobody needs to know. */
        RETURNING,
        SILENT,
    }

    private val antenna = Antenna(desk, station)
    private val detour = Detour(
        desk, antenna,
        isNeeded = ::isTooBad, spared = { if (air != Air.SOUNDING) askInTime() }, mayReturn = ::mayReturn,
        begins = ::handOver, over = ::comeBack, blocked = ::stayBehind,
    )

    /** Looks at what the tuner sends to the player. */
    private lateinit var reception: Reception
    private var air = Air.TUNING
    private var paused = false
    private var decodable = true

    /** When it turned out that the device cannot decode the station. */
    private var failedAt = 0L

    /** On the detour the antenna got another chance after that. */
    private var hadChance = false

    /** The player has something to play, from wherever it is. */
    private var sounds = false

    /** It has given up on what it got so far. */
    private var isSpoilt = false

    /** Rings when silence has lasted too long. */
    private val patience = desk.alarm()
    private var delayMs = 0L
    private val gaps = Gaps(desk.loop)

    /** The sound had come and gone before it went this time. */
    private var flickers = false

    /** When the other frequencies were last tried, or not worth a try, because of a sound that comes and goes. */
    private var triedAt = -STAY_AWAY_MS

    var station
        get() = antenna.station
        set(value) {
            antenna.station = value
        }

    /** The station can be heard over the internet instead. */
    val isOnline get() = detour.isHeard

    /** The tuner fills the player, and does not only judge the reception. */
    val isOnAir get() = detour.feed == null && desk.dial.isTuned

    override val status: Status
        get() {
            val web = detour.feed
            return when {
                web != null -> if (isOnline) web.status else Status.GOING_ONLINE
                air == Air.TUNING -> if (isHopeless && detour.isAsking) Status.GOING_ONLINE else Status.TUNING
                air != Air.SILENT -> Status.NONE
                !decodable -> Status.UNPLAYABLE
                else -> if (desk.prefs.online && desk.allowance.isUsedUp) Status.NO_SIGNAL_NO_DATA else Status.NO_SIGNAL
            }
        }

    override val percent get() = detour.feed?.percent ?: 0
    override val spot get() = if (isWeb) antenna.best else antenna.spot
    override val stream get() = detour.feed?.stream.orEmpty()
    override val isWeb get() = detour.feed != null
    override val isHeld get() = detour.feed?.isHeld ?: false

    override fun open() {
        startProgramme()
        tune()
    }

    private fun startProgramme() {
        sounds = false
        isSpoilt = false
        delayMs = desk.delayMs
        reception = Reception(desk.loop, desk.openForDab())
    }

    private fun tune() {
        detour.forget()
        antenna.tune(reception)
        if (!desk.dial.isTuned) desk.dial.search()
        waitForSound(Air.TUNING)
    }

    private fun waitForSound(meanwhile: Air) {
        air = meanwhile
        gaps.silence()
        askInTime(FIRST_SOUND_MS)
        patience.set((if (air == Air.TUNING) FIRST_SOUND_MS else GAP_MS) + delayMs) { doubt() }
    }

    private fun doubt() {
        if (air == Air.TUNING && !antenna.isPromising) return lost()
        air = Air.TUNING
        patience.set(MORE_MS) { doubt() }
    }

    /** No signal here. [worked]: until a moment ago there was one. */
    private fun lost(worked: Boolean = false) {
        patience.stop()
        air = Air.SILENT
        askInTime()
        // Most holes are short, and the frequency that worked a moment ago is the best guess for a while.
        if (worked && !flickers) patience.set(HOLE_MS) { search() } else search()
    }

    private fun search() {
        if (decodable) antenna.search(Antenna.TRY_MS + delayMs)
    }

    /** How much silence speaks against the antenna. As long as the internet is no better, that is only the present one. */
    private val silentMs: Long get() = maxOf(reception.silentMs, if (detour.isReliable) gaps.lately else 0)

    /** No use waiting for a signal: the station has no frequency, or there has been no adapter for a while. */
    private val isHopeless get() = antenna.best == null || desk.dial.missingMs >= ASK_AFTER_MS

    /** The internet is asked as soon as there was too much silence, or nothing has come for the memory for so long. */
    private fun askInTime(leastMs: Long = 0) {
        detour.askAt(desk.loop.now + if (isHopeless) PASSING_MS else delayMs + maxOf(leastMs, ASK_AFTER_MS - silentMs))
    }

    /** The internet can do better than the antenna, and than the memory as long as there is sound in it. */
    private fun isTooBad(): Boolean = !decodable || (isHopeless || silentMs >= FLICKER_MS) && (air != Air.SOUNDING || desk.isLive)

    /** What the device cannot decode is of no use. But it may only have been busy, so it tries once more after a while. */
    private fun mayReturn(): Boolean = decodable || !hadChance && !paused && desk.loop.now >= failedAt + RETRY_MS

    /** The internet takes over. */
    private fun handOver() {
        sounds = false
        isSpoilt = false
        patience.stop()
    }

    /** The antenna is good enough again. */
    private fun comeBack() {
        if (!decodable) hadChance = true
        takeOver()
        flickers = false
        gaps.distrust()
        triedAt = desk.loop.now
    }

    /** What is in the memory will be heard. In a pause even a stream that was of no use leaves what came before it. */
    private val keepsMemory get() = paused || !isSpoilt && !desk.isLive

    /** From the internet to the antenna. Whoever is behind keeps their place. */
    private fun takeOver() {
        if (!keepsMemory) return open()
        delayMs = desk.delayMs
        reception = Reception(desk.loop, desk.goOnForDab())
        antenna.tune(reception)
        if (!sounds && !paused) return waitForSound(Air.TUNING)
        air = if (sounds) Air.SOUNDING else Air.TUNING
        gaps.sound()
    }

    /** There is no detour. */
    private fun stayBehind() {
        if (keepsMemory) return takeOver()
        startProgramme()
        antenna.tune(reception)
        gaps.silence()
        lost()
    }

    override fun sounding(on: Boolean) {
        sounds = on
        when {
            detour.feed != null -> detour.sounding(on)
            on -> {
                air = Air.SOUNDING
                decodable = true
                gaps.sound()
                patience.stop()
                // Another frequency may do better than the one whose sound came and went.
                if (!flickers || antenna.isElsewhere) detour.forget()
                // What comes from the memory says nothing about the frequency.
                if (desk.isLive) antenna.works()
            }
            air == Air.SOUNDING -> {
                air = Air.GAP
                if (!paused) fallSilent()
            }
        }
    }

    private fun fallSilent() {
        // The memory has come to its end, and nothing will follow.
        if (isHopeless) return waitForSound(Air.TUNING)
        val lately = gaps.lately
        flickers = lately >= FLICKER_MS
        if (flickers) detour.stayFor(STAY_AWAY_MS)
        gaps.silence()
        askInTime()
        // Each gap may be too short to be mentioned, but another frequency may have none at all.
        if (lately >= STUTTER_MS && antenna.hasOthers && desk.loop.now >= triedAt + STAY_AWAY_MS) {
            triedAt = desk.loop.now
            return lost()
        }
        patience.set(GAP_MS + delayMs) { lost(worked = !antenna.isSearching) }
    }

    /** Comes about once a second while the tuner is at work. */
    fun watch() {
        if (detour.feed != null || air != Air.SOUNDING && air != Air.RETURNING) return
        if (reception.steadyMs >= PROOF_MS) return antenna.works()
        // While the memory sounds nobody hears that the tuner receives nothing any more, but it will be missing later.
        val isUnheard = paused || !desk.isLive
        val isLost = reception.silentMs >= GAP_MS + HOLE_MS && antenna.stayedMs >= FIRST_SOUND_MS
        if (isUnheard && isLost && !antenna.isSearching) antenna.search()
    }

    override fun filling(percent: Int) {
        detour.feed?.filling(percent)
    }

    override fun undecodable() {
        sounds = false
        isSpoilt = true
        detour.feed?.let { return it.undecodable() }
        val waitMs = if (decodable) SOON_MS else RETRY_MS
        decodable = false
        failedAt = desk.loop.now
        antenna.stop()
        if (paused) {
            air = Air.SILENT
            return
        }
        // There is nothing to wait for.
        detour.forget()
        gaps.distrust()
        lost()
        // The device may only have been busy with something else.
        patience.set(waitMs) {
            startProgramme()
            antenna.tune(reception)
        }
    }

    override fun pause() {
        paused = true
        if (detour.feed != null) return detour.pause()
        patience.stop()
        detour.forget()
        gaps.sound()
        if (air != Air.SOUNDING) antenna.rest()
    }

    override fun resume() {
        paused = false
        when {
            detour.feed != null -> if (detour.isAllowed) detour.resume() else {
                detour.close()
                takeOver()
            }
            !decodable -> startOver()
            air == Air.SOUNDING -> if (!desk.dial.isTuned) desk.dial.search()
            desk.dial.isTuned -> waitForSound(if (air == Air.RETURNING) air else Air.TUNING)
            else -> tune()
        }
    }

    override fun again() {
        val web = detour.feed
        when {
            web != null -> web.again()
            !decodable -> startOver()
            air == Air.SILENT -> tune()
            !desk.dial.isTuned -> desk.dial.search()
        }
    }

    private fun startOver() {
        detour.close()
        decodable = true
        open()
    }

    override fun networkCame() = detour.networkCame()

    override fun hold() {
        detour.feed?.hold()
    }

    override fun close() {
        patience.stop()
        antenna.stop()
        detour.close()
    }

    /** The tuner went away, or it is there again. */
    fun tunerChanged() {
        when {
            desk.dial.isTuned -> Unit
            !desk.dial.isReady -> if (air == Air.SILENT && detour.feed == null && !paused) search()
            detour.feed != null -> detour.listenAside()
            // The memory still has sound, and goes on filling up.
            air == Air.SOUNDING || paused && desk.player.kept > 0 -> antenna.tune(reception)
            !paused -> if (decodable) tune() else startOver()
        }
    }

    /** The listener changed how to deal with a missing signal, or the data for the internet is used up. */
    fun wishesChanged() {
        when {
            detour.feed == null -> if (!paused && air != Air.SOUNDING && air != Air.LENT) {
                detour.forget()
                askInTime()
                if (air == Air.SILENT) search()
            }
            detour.isAllowed -> if (!paused) detour.listenAside()
            paused -> hold()
            else -> detour.end()
        }
    }

    /** Lends the tuner to traffic news. Until [takeBack] this station does nothing. */
    fun lend() {
        air = Air.LENT
        patience.stop()
        detour.forget()
        gaps.sound()
        antenna.stop()
    }

    fun takeBack() {
        antenna.tune(reception, antenna.spot)
        if (paused) air = Air.RETURNING else waitForSound(Air.RETURNING)
    }

    private companion object {
        const val FIRST_SOUND_MS = 5_000L
        const val MORE_MS = 3_000L

        /** Shorter gaps are not worth mentioning. */
        const val GAP_MS = 2_000L
        const val HOLE_MS = 5_000L

        /** Sound that has come for so long proves the frequency. */
        const val PROOF_MS = 1_000L

        /** So much silence is too much. */
        const val ASK_AFTER_MS = 10_000L

        /** Someone who steps through the stations is gone by then. */
        const val PASSING_MS = 500L
        const val FLICKER_MS = 5_000L

        /** By then nothing else has helped against gaps. It is less than [Gaps.MOST_MS], as there is some sound between them. */
        const val STUTTER_MS = 8_000L
        const val STAY_AWAY_MS = 120_000L

        // How long to wait after a sound that could not be decoded.
        const val SOON_MS = 5_000L
        const val RETRY_MS = 60_000L
    }
}
