package me.ri3d.welle.radio

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.Player
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import me.ri3d.welle.net.OnlineStations
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.WebStream
import me.ri3d.welle.system.AudioFocus
import me.ri3d.welle.system.Focus
import kotlin.random.Random

/** A car on the road: transmitters and mobile networks come and go, and so do adapters and phone calls. A tick is 100 ms. */
class World(seed: Int, val prefs: Prefs = Prefs(Prefs.Memory())) {
    val random = Random(seed)
    val loop = FakeLoop()
    val library = Library(null)

    /** The frequencies that can be received here. */
    val receivable = HashSet<Int>()
    var hasNetwork = true

    val player = Deck()
    val tuner = Adapter()
    val web = Net()
    val focus = Phone()
    val meter = FakeMeter()
    val online = object : OnlineStations {
        override fun address(station: Station, done: (String?) -> Unit) {
            val address = if (hasNetwork && station.sid % 3 != 0) "http://online.example/${station.sid}" else null
            if (random.nextBoolean()) done(address) else loop.later(random.nextLong(5_000)) { done(address) }
        }
    }

    init {
        STATIONS.forEach(library::add)
    }

    val engine = Engine(prefs, library, tuner, player, web, online, focus, meter, loop)

    fun tick() {
        tuner.tick()
        web.tick()
        player.tick()
        loop.pass(100)
    }

    /** Plays a tape as the real player does, without any sound. Times are in milliseconds. */
    inner class Deck : Player {
        inner class Tape(var keep: Int, var reserve: Int) : Sink {
            private var source: Any? = null
            private var frame = 0
            var end = 0
            var place = 0
            var paused = false
            var sounds = false
            var isLive = true
            var records = true
            var isSpoilt = false

            /** Only what comes from the last source gets on the tape. */
            fun source() = object : Sink by this {
                init {
                    source = this
                }

                override fun format(format: Format) {
                    if (source === this) this@Tape.format(format)
                }

                override fun frame(data: ByteArray) {
                    if (source === this) this@Tape.frame(data)
                }
            }

            override fun format(format: Format) {
                frame = (format.frameUs / 1000).toInt()
            }

            override fun frame(data: ByteArray) {
                if (!records || this !== programme && this !== interlude) return
                check(frame > 0) { "A frame came before its format" }
                end += frame
                place = maxOf(place, end - maxOf(keep, reserve) - 5_000)
            }

            override fun text(text: RadioText) = Unit
            override fun slide(slide: Slide) = Unit
        }

        var programme: Tape? = null
        var interlude: Tape? = null
        private val active get() = interlude ?: programme

        /** The loudspeakers move, unless the volume is 0. */
        val plays get() = active?.let { it.sounds && !it.paused } ?: false

        /** What came so far, and what still comes, is nothing this device can decode. */
        fun spoil() {
            val tape = active ?: return
            tape.isSpoilt = true
            tape.sounds = false
            listener!!.undecodable()
        }

        fun tick() {
            val tape = active ?: return
            if (tape.paused || tape.isSpoilt) return
            if (tape.sounds) {
                tape.place += 100
                if (tape.place >= tape.end) {
                    tape.place = tape.end
                    tape.sounds = false
                    listener!!.sounding(false)
                }
            } else if (tape.end - tape.place >= tape.reserve) {
                tape.sounds = true
                listener!!.sounding(true)
            } else {
                listener!!.filling((tape.end - tape.place) * 100 / tape.reserve)
            }
        }

        override fun open(keepSeconds: Int, reserveMs: Int): Sink {
            interlude = null
            return Tape(keepSeconds * 1000, reserveMs).also { programme = it }.source()
        }

        override fun goOn(reserveMs: Int): Sink {
            check(interlude == null)
            return programme!!.also { it.reserve = reserveMs }.source()
        }

        override fun keep(seconds: Int) {
            programme?.keep = seconds * 1000
        }

        override fun close() {
            programme = null
            interlude = null
        }

        override fun interlude(reserveMs: Int): Sink {
            programme!!.records = false
            return Tape(0, reserveMs).also { interlude = it }
        }

        override fun endInterlude() {
            checkNotNull(interlude)
            interlude = null
            programme!!.run {
                records = true
                sounds = false
                if (isLive) place = end
            }
        }

        override fun pause() = programme!!.run {
            paused = true
            isLive = false
        }

        override fun play() = programme!!.run { paused = false }

        override fun back(seconds: Int) = programme!!.run {
            isLive = false
            place = maxOf(0, end - keep, place - seconds * 1000)
        }

        override fun live() = programme!!.run {
            isLive = true
            place = maxOf(place, end - reserve)
        }

        override val behind get() = programme?.run { if (isLive) 0 else maxOf(0, end - place - reserve) / 1000 } ?: 0
        override val kept get() = programme?.run { maxOf(behind, minOf(end, keep) / 1000) } ?: 0
        override val isFull get() = programme?.run { paused && end - place >= keep } ?: false
        override var volume = 1f
        override var evenVolume = false
        override var lessNoise = false
        override fun spectrum(into: FloatArray) = plays
        override var listener: Player.Listener? = null
    }

    /** The adapter, and the stations that come out of it. When it was away, it goes on with what it did before. */
    inner class Adapter : Tuner {
        override var state = TunerState.NONE
        override var listener: Tuner.Listener? = null
        var isPlugged = true
        var spot: Spot? = null
        var scanning: Int? = null
        private var station: Station? = null
        private var sink: Sink? = null
        private var ready = 0L
        private var ticks = 0
        private var news: Int? = null
            set(value) {
                field = value
                isNewsTold = false
            }
        private var isNewsTold = false
        override val newsOn get() = setOfNotNull(news.takeIf { isNewsTold })

        fun becomes(state: TunerState) {
            if (this.state == state) return
            this.state = state
            listener!!.tunerChanged(state)
        }

        override fun search() {
            if (state == TunerState.READY || state == TunerState.STARTING) return
            if (!isPlugged) return becomes(TunerState.NONE)
            becomes(TunerState.STARTING)
            loop.later(random.nextLong(3_000)) { if (state == TunerState.STARTING) becomes(TunerState.READY) }
        }

        override fun release() {
            idle()
            state = TunerState.NONE
        }

        override fun tune(station: Station, spot: Spot, sink: Sink) {
            check(state == TunerState.READY)
            if (this.spot?.khz != spot.khz) news = null
            ready = loop.now + if (this.spot?.khz == spot.khz) 200 else 900
            scanning = null
            this.station = station
            this.spot = spot
            this.sink = sink
            sink.format(FORMAT)
        }

        override fun stop() = idle()

        private fun idle() {
            station = null
            spot = null
            sink = null
            scanning = null
        }

        override fun scan(from: Int) {
            check(state == TunerState.READY)
            idle()
            scanning = from
        }

        override fun stopScan() {
            scanning = null
        }

        fun tick() {
            if (state != TunerState.READY) return
            ticks++
            val index = scanning
            if (index != null) {
                if (ticks % 5 == 0) scan(index, Band.channels[index].second)
                return
            }
            val khz = spot?.khz ?: return
            val isHere = khz in receivable
            if (ticks % 10 == 0) listener!!.signal(if (isHere) random.nextInt(2, 5) else random.nextInt(0, 2))
            if (!isHere || loop.now < ready) return
            if (station!!.spots.any { it.khz == khz }) repeat(5) { sink?.frame(FRAME) }
            when {
                news == null && random.nextInt(600) == 0 -> news = STATIONS.filter { !it.isWeb && it.spots.any { it.khz == khz } }.random(random).sid
                news != null && random.nextInt(300) == 0 -> listener!!.trafficNews(news!!, false).also { news = null }
                // The real one tells it only once, too.
                news != null && !isNewsTold && random.nextInt(10) == 0 -> {
                    isNewsTold = true
                    listener!!.trafficNews(news!!, true)
                }
            }
        }

        private fun scan(index: Int, khz: Int) {
            listener!!.scanning(index)
            if (khz in receivable) STATIONS.forEach { if (it.spots.any { it.khz == khz }) listener!!.found(it.copy(spots = it.spots.filter { it.khz == khz })) }
            // The listener's answer to a found station may have ended the scan.
            if (scanning != index) return
            if (index < Band.channels.lastIndex) scanning = index + 1 else {
                scanning = null
                listener!!.scanDone()
            }
        }
    }

    /** The mobile network. */
    inner class Net : WebStream {
        var url: String? = null
        private var sink: Sink? = null
        private var ear: WebStream.Listener? = null
        private var isOpen = false
        private var wasOpen = false
        private var since = 0L
        private var wait = 0L
        private var ticks = 0

        override var hold = false
            set(value) {
                field = value
                isOpen = false
                begin()
            }

        private fun begin() {
            since = loop.now
            wait = random.nextLong(200, 3_000)
        }

        override fun open(url: String, quality: Quality, sink: Sink, listener: WebStream.Listener) {
            this.url = url
            this.sink = sink
            ear = listener
            isOpen = false
            wasOpen = false
            begin()
        }

        override fun close() {
            url = null
            isOpen = false
        }

        fun tick() {
            if (url == null || hold) return
            ticks++
            when {
                isOpen && hasNetwork -> {
                    since = loop.now
                    repeat(6) { sink!!.frame(FRAME) }
                    if (ticks % 10 == 0) ear!!.loaded(16_000)
                }
                isOpen -> if (loop.now - since > 8_000) {
                    isOpen = false
                    begin()
                    ear!!.lost()
                }
                hasNetwork -> if (loop.now - since >= wait) {
                    isOpen = true
                    wasOpen = true
                    since = loop.now
                    sink!!.format(FORMAT)
                    ear!!.connected(StreamInfo("AAC", 96))
                }
                loop.now - since > (if (wasOpen) 120_000 else 20_000) -> {
                    val last = ear!!
                    close()
                    last.failed()
                }
            }
        }
    }

    /** Other apps and calls. */
    inner class Phone : AudioFocus {
        override var focus = Focus.GONE
        override var listener: ((Focus) -> Unit)? = null
        override var othersPlay = false
        var isCalling = false
        private var isAsked = false

        override fun request(): Boolean {
            if (isCalling) return false
            isAsked = true
            focus = Focus.FULL
            return true
        }

        override fun release() {
            isAsked = false
            focus = Focus.GONE
        }

        private fun becomes(focus: Focus) {
            this.focus = focus
            listener!!(focus)
        }

        /** Something else wants the sound, and gives it back if it can. */
        fun disturb(by: Focus) {
            if (!isAsked) return
            becomes(by)
            if (by == Focus.GONE) return
            isCalling = by == Focus.BRIEFLY_SILENT
            loop.later(random.nextLong(1_000, 40_000)) {
                isCalling = false
                if (isAsked && focus == by) becomes(Focus.FULL)
            }
        }
    }

    companion object {
        private val FORMAT = Format(Codec.AAC_960, 48000, 2)
        private val FRAME = ByteArray(1)
        val SPOTS = listOf(Bench.BERLIN, Bench.BRANDENBURG, Bench.GERMANY)
        val STATIONS = listOf(
            Bench.ONE, Bench.FRITZ, Bench.INFO, Bench.DLF, Bench.SALAD, Bench.FIP,
            Bench.dab("Everywhere", 0xD301, Bench.BERLIN, Bench.BRANDENBURG, Bench.GERMANY),
            Bench.dab("Nowhere", 0xD303),
        )
    }
}
