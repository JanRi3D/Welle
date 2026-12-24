package me.ri3d.welle.radio

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.Player
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import me.ri3d.welle.net.DataMeter
import me.ri3d.welle.net.OnlineStations
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.Usage
import me.ri3d.welle.net.WebStream
import me.ri3d.welle.system.AudioFocus
import me.ri3d.welle.system.Focus

/** A main thread whose time only passes when a test says so. */
class FakeLoop : Loop {
    private class Task(val at: Long, val action: () -> Unit)

    private val tasks = ArrayList<Task>()

    /** How many things are still to be done later. */
    val waiting get() = tasks.size

    override var now = 1_000_000L
        private set

    override fun post(action: () -> Unit) {
        later(0, action)
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + ms, action)
        tasks += task
        return { tasks -= task }
    }

    /** Lets time pass, and does what is due in the meantime. */
    fun pass(ms: Long) {
        val end = now + ms
        while (true) {
            val next = tasks.minByOrNull { it.at }?.takeIf { it.at <= end } ?: break
            tasks -= next
            now = maxOf(now, next.at)
            next.action()
        }
        now = end
    }
}

class FakePlayer(private val log: MutableList<String>) : Player {
    /** What the player was given to fill. */
    inner class Tape(val keep: Int, val reserve: Int) : Sink {
        var frames = 0
        override fun format(format: Format) = Unit
        override fun frame(data: ByteArray) {
            frames++
        }

        override fun text(text: RadioText) = Unit
        override fun slide(slide: Slide) = Unit
    }

    /** The programme, and what interrupts it. */
    var tape: Tape? = null
    var interlude: Tape? = null
    var paused = false

    override var behind = 0
    override var kept = 0
    override var isFull = false
    var silent = false

    override var volume = -1f
        set(value) {
            field = value
            log += "volume ${(value * 100).toInt()}"
        }
    override var evenVolume = false
    override var lessNoise = false
    override var listener: Player.Listener? = null

    override fun open(keepSeconds: Int, reserveMs: Int): Sink {
        check(interlude == null) { "A programme was opened during an interlude" }
        log += "open $keepSeconds s $reserveMs ms"
        behind = 0
        kept = 0
        isFull = false
        paused = false
        return Tape(keepSeconds, reserveMs).also { tape = it }
    }

    override fun goOn(reserveMs: Int): Sink {
        val old = checkNotNull(tape) { "There is nothing to go on with" }
        check(interlude == null) { "A programme went on during an interlude" }
        log += "go on $reserveMs ms"
        return Tape(old.keep, reserveMs).also { tape = it }
    }

    override fun keep(seconds: Int) {
        log += "keep $seconds s"
    }

    override fun close() {
        log += "close"
        tape = null
        interlude = null
        paused = false
        behind = 0
        kept = 0
    }

    override fun interlude(reserveMs: Int): Sink {
        check(tape != null && interlude == null) { "There is nothing to interrupt" }
        log += "interlude $reserveMs ms"
        return Tape(0, reserveMs).also { interlude = it }
    }

    override fun endInterlude() {
        check(interlude != null) { "There is no interlude to end" }
        log += "end interlude"
        interlude = null
    }

    override fun pause() {
        check(tape != null) { "There is nothing to pause" }
        log += "pause"
        paused = true
    }

    override fun play() {
        check(tape != null) { "There is nothing to play" }
        log += "play"
        paused = false
    }

    override fun back(seconds: Int) {
        log += "back $seconds"
        behind += seconds
    }

    override fun live() {
        log += "live"
        behind = 0
    }

    override fun spectrum(into: FloatArray) = !silent

    fun sounds(on: Boolean = true) = listener!!.sounding(on)
}

class FakeTuner(private val log: MutableList<String>) : Tuner {
    override var state = TunerState.NONE
    override var listener: Tuner.Listener? = null

    var station: Station? = null
    var spot: Spot? = null
    var sink: Sink? = null
    var scanning: Int? = null
    override val newsOn = LinkedHashSet<Int>()

    /** What a search finds. */
    var found: TunerState? = null

    override fun search() {
        log += "search"
        found?.let(::becomes)
    }

    override fun release() {
        log += "release"
        idle()
        state = TunerState.NONE
    }

    override fun tune(station: Station, spot: Spot, sink: Sink) {
        check(state == TunerState.READY) { "The tuner is not ready" }
        log += "tune ${station.name} ${spot.khz}"
        idle()
        this.station = station
        this.spot = spot
        this.sink = sink
    }

    override fun stop() {
        log += "stop"
        idle()
    }

    override fun scan(from: Int) {
        check(state == TunerState.READY) { "The tuner is not ready" }
        log += "scan $from"
        idle()
        scanning = from
    }

    override fun stopScan() {
        log += "stop scan"
        scanning = null
    }

    private fun idle() {
        station = null
        spot = null
        sink = null
        scanning = null
    }

    fun becomes(state: TunerState) {
        this.state = state
        if (state != TunerState.READY) idle()
        listener!!.tunerChanged(state)
    }

    fun signal(level: Int) = listener!!.signal(level)

    fun news(sid: Int, on: Boolean) {
        if (on) newsOn += sid else newsOn -= sid
        listener!!.trafficNews(sid, on)
    }
}

class FakeWeb(private val log: MutableList<String>) : WebStream {
    var url: String? = null
    var quality: Quality? = null
    var sink: Sink? = null
    var ear: WebStream.Listener? = null

    override var hold = false
        set(value) {
            if (field != value) log += if (value) "hold" else "go on"
            field = value
        }

    override fun open(url: String, quality: Quality, sink: Sink, listener: WebStream.Listener) {
        log += "web $url $quality"
        this.url = url
        this.quality = quality
        this.sink = sink
        ear = listener
    }

    override fun close() {
        log += "web close"
        url = null
        sink = null
    }

    fun connects(codec: String = "MP3", kbps: Int = 128) = ear!!.connected(StreamInfo(codec, kbps))
}

class FakeOnline : OnlineStations {
    val addresses = HashMap<String, String>()
    val questions = ArrayList<Pair<Station, (String?) -> Unit>>()

    /** The answer comes only when the test gives it. */
    var isSlow = false

    override fun address(station: Station, done: (String?) -> Unit) {
        questions += station to done
        if (!isSlow) done(addresses[station.id])
    }
}

class FakeFocus(private val log: MutableList<String>) : AudioFocus {
    override var focus = Focus.GONE
    override var listener: ((Focus) -> Unit)? = null
    override var othersPlay = false
    var isGranted = true
    var requests = 0

    override fun request(): Boolean {
        requests++
        log += "ask"
        if (isGranted) focus = Focus.FULL
        return isGranted
    }

    override fun release() {
        log += "let go"
        focus = Focus.GONE
    }

    fun becomes(focus: Focus) {
        this.focus = focus
        listener!!(focus)
    }
}

class FakeMeter : DataMeter {
    override var month = Usage()
    override val lastMonth = Usage()
    override val since = 0L
    override val changes = Changes<Usage>()
    override var isOver = false

    override fun add(bytes: Long, forDab: Boolean) {
        month = if (forDab) month.copy(dab = month.dab + bytes) else month.copy(web = month.web + bytes)
        changes.tell(month)
    }
}

/** An engine with everything it needs, and a few stations. */
class Bench(
    val prefs: Prefs = Prefs(Prefs.Memory()),
    val library: Library = Library(null),
    stations: List<Station> = listOf(ONE, FRITZ, INFO, DLF, SALAD, FIP),
    tuner: TunerState = TunerState.READY,
) {
    /** What the engine asked the devices to do. */
    val log = ArrayList<String>()
    val loop = FakeLoop()
    val player = FakePlayer(log)
    val tuner = FakeTuner(log).also { it.state = tuner }
    val web = FakeWeb(log)
    val online = FakeOnline()
    val focus = FakeFocus(log)
    val meter = FakeMeter()
    val engine: Engine

    /** Every state that was told, in the order it was told. */
    val told = ArrayList<RadioState>()

    init {
        stations.forEach(library::add)
        engine = Engine(prefs, library, this.tuner, player, web, online, focus, meter, loop)
        engine.changes += { told += it }
        log.clear()
    }

    val state get() = engine.state

    /** What was asked since the last look, without the volume. */
    fun news(): List<String> = log.filterNot { it.startsWith("volume") }.also { log.clear() }

    fun pass(seconds: Number) = loop.pass((seconds.toDouble() * 1000).toLong())

    /** Tunes to a DAB station that comes in well. */
    fun hear(station: Station = ONE) {
        engine.play(station)
        player.sounds()
        if (!station.isWeb) tuner.signal(4)
        check(state.status == Status.NONE && state.on)
    }

    /** A web station that plays. */
    fun surf(station: Station = SALAD) {
        engine.play(station)
        web.connects()
        player.sounds()
        check(state.status == Status.NONE && state.on)
    }

    /** The tuned frequency brings the station without a gap. */
    fun receive(seconds: Int, level: Int = 4) {
        val sink = tuner.sink ?: return pass(seconds)
        sink.format(FORMAT)
        repeat(seconds * 10) {
            if (tuner.sink !== sink) return pass((seconds * 10 - it) / 10.0)
            repeat(5) { sink.frame(ByteArray(1)) }
            if (it % 10 == 0) tuner.signal(level)
            loop.pass(100)
        }
    }

    companion object {
        val BERLIN = Spot(194064, 0x11C1, "rbb Berlin")
        val BRANDENBURG = Spot(211648, 0x11C2, "rbb Brandenburg")
        val GERMANY = Spot(178352, 0x10BC, "DR Deutschland")
        val HERE = Spot(229072, 0x1234, "Test")

        fun dab(name: String, sid: Int, vararg spots: Spot) =
            Station(Station.dabId(sid), name, Source.DAB, sid = sid, ecc = 0xE0, kbps = 96, spots = spots.toList())

        val ONE = dab("radioeins", 0xD0B1, BERLIN)
        val FRITZ = dab("Fritz", 0xD0B2, BERLIN, BRANDENBURG)
        val INFO = dab("Inforadio", 0xD0B3, BERLIN)
        val DLF = dab("Deutschlandfunk", 0xD210, GERMANY)
        val SALAD = Station.web("Groove Salad", "http://ice.example/salad")
        val FIP = Station.web("FIP", "http://fip.example/live")

        /** 20 ms a frame. */
        val FORMAT = Format(Codec.AAC_960, 48000, 2)
    }
}
