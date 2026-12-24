package me.ri3d.welle.radio

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.Player
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.net.DataMeter
import me.ri3d.welle.net.OnlineStations
import me.ri3d.welle.net.WebStream
import me.ri3d.welle.system.AudioFocus
import me.ri3d.welle.system.Focus

/**
 * The radio itself: it knows what the listener wants, and gets it from the antenna or the internet.
 *
 * Whatever the listener does and whatever the parts of the radio tell is one step. A step that comes up during another
 * one waits for its end, and the others see the new [state] only when all is done. So nobody ever meets half a change.
 */
class Engine(
    private val prefs: Prefs,
    private val library: Library,
    private val tuner: Tuner,
    private val player: Player,
    web: WebStream,
    onlineStations: OnlineStations,
    focus: AudioFocus,
    private val meter: DataMeter,
    loop: Loop,
) : Radio {
    override val changes = Changes<RadioState>()

    private val steps = ArrayDeque<() -> Unit>()
    private var stepping = false

    private val dial = Dial(tuner, loop)
    private val voice = Voice(prefs, player, focus, Alarm(loop, ::step), ::soundIsBack)
    private val allowance = Allowance(prefs, meter)
    private val desk = Desk(prefs, player, dial, web, onlineStations, voice, allowance, loop, ::step, ::loaded)
    private val traffic = TrafficNews(desk, ::newsOver)
    private val scan = Scan(tuner, library)

    private var station: Station? = null
    private var on = false

    /** Why it is silent, if not because the listener paused it. */
    private var reason: Status? = null

    /** What the player plays, or is paused in. Null while the radio is quite off. */
    private var feed: Feed? = null

    private var behind = 0
    private var kept = 0
    private val clock = desk.alarm()

    /** Rings when the sound has been away for so long that loading more is a waste. */
    private val unheard = desk.alarm()
    private var started = false

    override var state = RadioState()
        private set

    init {
        player.listener = PlayerEar()
        tuner.listener = TunerEar()
        focus.listener = { now -> step { focusChanged(now) } }
        library.changes += { step(::libraryChanged) }
        prefs.changes += { name -> step { prefChanged(name) } }
        player.evenVolume = prefs.evenVolume
        player.lessNoise = prefs.lessNoise
        voice.apply()
        station = favourite()
        state = snapshot()
    }

    private fun step(what: () -> Unit) {
        steps += what
        if (stepping) return
        stepping = true
        try {
            do {
                while (steps.isNotEmpty()) steps.removeFirst().invoke()
                val now = snapshot()
                if (now != state) {
                    state = now
                    changes.tell(now)
                }
            } while (steps.isNotEmpty())
        } finally {
            stepping = false
        }
    }

    private fun snapshot(): RadioState {
        val feed = feed
        val status = when {
            traffic.isOn || on -> if (voice.isMuted) Status.MUTED else if (traffic.isOn || feed == null) Status.NONE else feed.status
            else -> reason ?: if (prefs.paused) Status.PAUSED else Status.NONE
        }
        return RadioState(
            station = station,
            on = on,
            status = status,
            percent = if (status == Status.BUFFERING && feed != null) feed.percent else 0,
            text = desk.words.text,
            slide = desk.words.slide,
            signal = dial.level,
            spot = if (feed != null) feed.spot else station?.let(desk.lastHeard::spot),
            stream = feed?.stream.orEmpty(),
            online = (feed as? DabFeed)?.isOnline ?: false,
            behind = behind,
            kept = kept,
            traffic = traffic.station,
            tuner = tuner.state,
            searched = dial.searched,
            scan = scan.state,
        )
    }

    /** Some stations send nothing but their own name, and that is on the screen already. */
    private fun isOnlyName(text: RadioText) = Station.plain(text.text) == Station.plain(station?.name.orEmpty())

    // What the listener does

    override fun play(station: Station) = step { library[station.id]?.let { listen(it) } }

    override fun play() = step {
        // Traffic news end by themselves; whoever wants the radio to play has what he wants.
        if (on && traffic.isOn) voice.ask() else station?.let { listen(it) }
    }

    override fun toggle() = step {
        when {
            !on && traffic.isOn -> traffic.leave()
            on && !voice.isTaken -> rest()
            on && traffic.isOn -> voice.ask()
            else -> station?.let { listen(it) }
        }
    }

    override fun pause() = step(::rest)

    override fun next() = go(1)
    override fun previous() = go(-1)
    private fun go(by: Int) = step { neighbour(library, station, by, prefs.stepAll)?.let { listen(it, passing = true) } }

    override fun back() = step {
        if (feed != null && !traffic.isOn) {
            player.back(30)
            look()
        }
    }

    override fun live() = step {
        traffic.leave()
        // What was not loaded in the meantime is missing between here and live.
        if (feed?.isHeld == true) shut()
        if (feed != null) player.live()
        station?.let { listen(it) }
    }

    override fun skipTraffic() = step { traffic.leave() }

    override fun search() = step { dial.search() }

    override fun start() = step {
        if (!started && prefs.searchAtStart) dial.search()
        started = true
    }

    override fun networkCame() = step { if (on) feed?.networkCame() }

    override fun close() = step {
        scan.pause()
        stop()
        dial.release()
        allowance.startOver()
        started = false
    }

    override fun spectrum(into: FloatArray) = (on || traffic.isOn) && !voice.isMuted && player.spectrum(into)

    /** Plays a station, or goes on with it. [passing]: the listener steps through the stations and may not stay. */
    private fun listen(chosen: Station, passing: Boolean = false) {
        val other = chosen.id != station?.id
        val rested = !on
        scan.pause()
        scan.forgetInterruption()
        // Who only steps past a web station has not agreed to anything.
        if (reason == Status.DATA_USED_UP && !passing && (chosen.isWeb || !other)) allowance.goOn()
        prefs.lastStation = chosen.id
        prefs.paused = false
        station = chosen
        if (chosen.isWeb && allowance.isUsedUp) return stop(Status.DATA_USED_UP)

        on = true
        reason = null
        unheard.stop()
        if (!voice.ask()) holdLater()
        val same = feed.takeUnless { other || rested && !desk.keeps }
        if (same == null) return open(chosen, passing)
        traffic.leave()
        if (rested) {
            same.resume()
            player.play()
            lookForNews()
        } else {
            same.again()
        }
        look()
    }

    private fun open(chosen: Station, passing: Boolean) {
        // What was set aside for traffic news must not sound again.
        if (traffic.isOn) player.close()
        traffic.drop()
        feed?.close()
        if (chosen.isWeb) dial.stop()
        feed = if (chosen.isWeb) WebFeed(desk, chosen.url, if (passing) PASSING_MS else 0) else DabFeed(desk, chosen)
        feed?.open()
        look()
    }

    /** The listener paused the radio. */
    private fun rest() {
        prefs.paused = true
        reason = null
        scan.forgetInterruption()
        traffic.leave()
        if (!on) return
        on = false
        unheard.stop()
        val feed = feed ?: return
        if (keeps(feed)) {
            player.pause()
            feed.pause()
        } else {
            shut()
        }
        voice.release()
        look()
    }

    /** Whether something goes on during a pause: the memory fills up, or the tuner waits for traffic news. */
    private fun keeps(feed: Feed) = desk.keeps || prefs.traffic && prefs.trafficWhilePaused && !feed.isWeb

    /** Silence, for another [reason] than a pause. The next play starts anew. */
    private fun stop(why: Status? = null) {
        shut()
        desk.words = Words()
        on = false
        reason = why
        unheard.stop()
        voice.release()
    }

    private fun shut() {
        if (feed == null) return
        traffic.drop()
        feed?.close()
        feed = null
        dial.stop()
        player.close()
        look()
    }

    /** Asks the player where in time it is, and does so again before long. */
    private fun look() {
        val feed = feed
        if (feed == null) {
            behind = 0
            kept = 0
            return clock.stop()
        }
        if (!traffic.isOn) {
            behind = if (desk.keeps) player.behind else 0
            kept = if (desk.keeps) player.kept else 0
        }
        if (!on && player.isFull) feed.hold()
        clock.set(if (on && behind == 0) 10_000 else 1_000, ::look)
    }

    // The scan

    override fun setScanMode(mode: ScanMode) = step { scan.setMode(mode) }

    override fun startScan() = step { if (!scan.isRunning) scanAfterSilence(scan::start) }

    override fun pauseScan() = step { scan.pause() }

    override fun continueScan() = step { if (scan.state.phase == ScanPhase.PAUSED) scanAfterSilence(scan::goOn) }

    override fun discardScan() = step { if (scan.discard() && !on) station?.let { listen(it) } }

    private fun scanAfterSilence(scan: (interrupts: Boolean) -> Unit) {
        if (!dial.isReady) return
        val played = on
        stop()
        scan(played)
    }

    // What happens by itself

    private fun favourite() = library[prefs.lastStation] ?: library.presets.firstNotNullOfOrNull { library[it] } ?: library.stations.firstOrNull()

    private fun libraryChanged() {
        val now = library[station?.id]
        if (now == null) {
            if (station != null) {
                stop()
                scan.forgetInterruption()
            }
            station = favourite()
        } else if (now != station) {
            station = now
            (feed as? DabFeed)?.station = now
        }
    }

    private fun prefChanged(name: String) {
        when (name) {
            Prefs::volume.name, Prefs::muteForOthers.name, Prefs::volumeForOthers.name -> voice.apply()
            Prefs::evenVolume.name -> player.evenVolume = prefs.evenVolume
            Prefs::lessNoise.name -> player.lessNoise = prefs.lessNoise
            Prefs::follow.name, Prefs::online.name, Prefs::atLimit.name, Prefs::dataLimit.name -> (feed as? DabFeed)?.wishesChanged()
            Prefs::traffic.name, Prefs::trafficWhilePaused.name -> newsWishChanged()
            Prefs::goBack.name -> {
                player.keep(prefs.goBack * 60)
                // Without a memory there is no button for that.
                if (on && behind > 0 && !desk.keeps) live()
            }
            Prefs::lastStation.name -> if (feed == null) station = favourite()
        }
    }

    private fun newsWishChanged() {
        if (prefs.traffic && (on || prefs.trafficWhilePaused)) return
        traffic.leave()
        // Without a memory the tuner only waited for news.
        if (!on && !desk.keeps) shut()
    }

    private fun focusChanged(now: Focus) {
        if (!voice.changed(now)) return
        when {
            !voice.isSilenced -> soundIsBack()
            now != Focus.GONE -> holdLater()
            !on -> traffic.leave()
            prefs.closeForOthers -> stop(Status.MUTED)
            else -> holdLater()
        }
    }

    /** A stream that nobody hears costs data for nothing. */
    private fun holdLater() = unheard.set(UNHEARD_MS) { feed?.hold() }

    private fun soundIsBack() {
        unheard.stop()
        if (on && feed?.isHeld == true) feed?.again()
        lookForNews()
    }

    private fun loaded(bytes: Long, forDab: Boolean) {
        meter.add(bytes, forDab)
        if (feed?.isWeb != true || !allowance.isUsedUp) return
        // The antenna may receive a DAB station again soon, and that costs nothing.
        (feed as? DabFeed)?.wishesChanged() ?: stop(Status.DATA_USED_UP)
    }

    /** News that began while nobody could hear them. */
    private fun lookForNews() {
        if (dial.level > 0) tuner.newsOn.toList().forEach(::newsBegan)
    }

    private fun newsBegan(sid: Int) {
        val feed = feed as? DabFeed ?: return
        val spot = feed.spot ?: return
        val speaker = library[Station.dabId(sid)] ?: return
        if (!prefs.traffic || !traffic.mayBegin(sid) || !feed.isOnAir) return
        if (on) {
            // The station itself reads them, and whoever leaves it then does not want to be led back.
            if (speaker.id == feed.station.id && desk.isLive) return traffic.ignore(sid)
            if (voice.isMuted) return
        } else {
            if (!prefs.trafficWhilePaused || voice.othersPlay) return
            if (!voice.ask()) return voice.release()
        }
        feed.lend()
        traffic.begin(speaker, sid, spot)
    }

    private fun newsOver() {
        if (!on) {
            player.pause()
            voice.release()
        }
        (feed as? DabFeed)?.takeBack()
        look()
    }

    private inner class PlayerEar : Player.Listener {
        override fun sounding(on: Boolean) = step {
            if (traffic.isOn) return@step traffic.sounding(on)
            feed?.sounding(on)
            // They may have begun on the detour, or during those of another station.
            if (on) lookForNews()
        }

        override fun filling(percent: Int) = step { if (!traffic.isOn) feed?.filling(percent) }
        override fun text(text: RadioText?) = step { if (feed != null) desk.words = desk.words.copy(text = text?.takeUnless(::isOnlyName)) }
        override fun slide(slide: Slide?) = step { if (feed != null) desk.words = desk.words.copy(slide = slide) }
        override fun format(format: Format) = Unit
        override fun undecodable() = step { if (traffic.isOn) traffic.leave() else feed?.undecodable() }
    }

    private inner class TunerEar : Tuner.Listener {
        override fun tunerChanged(state: TunerState) = step {
            dial.tunerChanged()
            if (state != TunerState.READY) {
                scan.pause()
                traffic.leave()
            }
            (feed as? DabFeed)?.tunerChanged()
        }

        override fun signal(level: Int) = step {
            val isBack = dial.signal(level)
            (feed as? DabFeed)?.watch()
            if (isBack) lookForNews()
        }

        override fun scanning(index: Int) = step { scan.reached(index) }
        override fun found(station: Station) = step { scan.found(station) }
        override fun scanDone() = step {
            // The sound made way for the scan, but it does not cut off what the listener has turned to since.
            if (scan.done() && !on && !voice.othersPlay) library[station?.id]?.let { listen(it) }
        }

        override fun trafficNews(sid: Int, on: Boolean) = step { if (on) newsBegan(sid) else traffic.ended(sid) }
    }

    private companion object {
        /** Someone who stays this long on a station wants to hear it. */
        const val PASSING_MS = 300L
        const val UNHEARD_MS = 60_000L
    }
}
