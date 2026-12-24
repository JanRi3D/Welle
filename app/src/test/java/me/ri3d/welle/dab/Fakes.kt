package me.ri3d.welle.dab

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** A clock that only goes when a test says so. */
internal class HandLoop : Loop {
    private class Task(var at: Long, val action: () -> Unit)

    private val tasks = ArrayList<Task>()
    override var now = 100_000L
        private set

    override fun post(action: () -> Unit) {
        later(0, action)
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + ms, action)
        tasks.add(task)
        return { tasks.remove(task) }
    }

    fun pass(ms: Long = 0) {
        val end = now + ms
        while (true) {
            val next = tasks.filter { it.at <= end }.minByOrNull { it.at } ?: break
            tasks.remove(next)
            now = maxOf(now, next.at)
            next.action()
        }
        now = end
    }

    /** The whole device sleeps. */
    fun sleep(ms: Long) {
        now += ms
        for (task in tasks) task.at += ms
    }

    val isIdle get() = tasks.isEmpty()
}

/** Writes down the commands with the time that has passed since the start. */
internal class FakeAdapter(private val loop: Loop, val events: Adapter.Events, private val log: MutableList<String>) : Adapter {
    private val born = loop.now
    var playing: Programme? = null

    override fun play(station: Station, spot: Spot, programme: Programme) {
        playing = programme
        note("play ${station.name} ${spot.khz}")
    }

    override fun stop() = note("stop")
    override fun scan(from: Int) = note("scan $from")
    override fun stopScan() = note("stopScan")
    override fun retune(khz: Int) = note("retune $khz")
    override fun close() = note("close")

    private fun note(what: String) {
        log.add("${loop.now - born} $what")
    }
}

internal class FakePort(private val loop: Loop) : Port {
    override var listener: Port.Listener? = null
    val plugged = LinkedHashMap<String, Boolean>()
    val allowed = HashSet<String>()
    val asked = ArrayList<String>()
    val adapters = ArrayList<FakeAdapter>()
    val log = ArrayList<String>()

    override fun devices() = LinkedHashMap(plugged)
    override fun isAllowed(name: String) = name in allowed

    override fun ask(name: String) {
        asked.add(name)
    }

    override fun connect(name: String, events: Adapter.Events) = FakeAdapter(loop, events, log).also { adapters.add(it) }

    fun plug(name: String, isAdapter: Boolean = true, isAllowed: Boolean = false) {
        plugged[name] = isAdapter
        if (isAllowed) allowed.add(name)
    }

    fun unplug(name: String) {
        plugged.remove(name)
        allowed.remove(name)
        listener?.unplugged(name)
    }

    fun answer(name: String, yes: Boolean) {
        if (yes) allowed.add(name)
        listener?.answered(name, yes)
    }
}

/** Writes down what arrives. */
internal class FakeSink : Sink {
    val log = ArrayList<String>()

    override fun format(format: Format) {
        log.add("${format.codec} ${format.rate}")
    }

    override fun frame(data: ByteArray) {
        log.add("frame ${data.joinToString(",")}")
    }

    override fun text(text: RadioText) {
        log.add("text ${text.text}")
    }

    override fun slide(slide: Slide) {
        log.add("slide ${slide.id}")
    }
}

internal class FakeListener : Tuner.Listener {
    val log = ArrayList<String>()
    var onNews: (Int, Boolean) -> Unit = { _, _ -> }
    var onScanDone: () -> Unit = {}
    var onState: (TunerState) -> Unit = {}

    override fun tunerChanged(state: TunerState) {
        log.add("$state")
        onState(state)
    }

    override fun signal(level: Int) {
        log.add("signal $level")
    }

    override fun scanning(index: Int) {
        log.add("scanning $index")
    }

    override fun found(station: Station) {
        log.add("found ${station.name}")
    }

    override fun scanDone() {
        log.add("scanDone")
        onScanDone()
    }

    override fun trafficNews(sid: Int, on: Boolean) {
        log.add("news ${Integer.toHexString(sid)} $on")
        onNews(sid, on)
    }
}

internal fun station(name: String, sid: Int) = Station(Station.dabId(sid), name, Source.DAB, sid = sid)

internal val nine = Spot(178352, 0x10BC, "Nine")
internal val ten = Spot(199360, 0x10BD, "Ten")
