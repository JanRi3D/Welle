package me.ri3d.welle.dab

import android.content.Context
import android.util.Log
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.dab.TunerState.ASKING
import me.ri3d.welle.dab.TunerState.DENIED
import me.ri3d.welle.dab.TunerState.LOST
import me.ri3d.welle.dab.TunerState.NONE
import me.ri3d.welle.dab.TunerState.READY
import me.ri3d.welle.dab.TunerState.STARTING
import me.ri3d.welle.dab.TunerState.UNSUPPORTED
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/**
 * The DAB adapter on the USB. One for the whole life of the process.
 *
 * From [search] to [release] it keeps an eye on what is plugged in, as Android does not always tell. What was wished
 * last, a station or a scan, waits for the adapter, and goes on when a lost one is back.
 *
 * Nothing reaches a sink any more once [tune], [stop], [scan] or [release] has returned. They wait for a call to the
 * sink that is under way, so nobody may hold a lock then that the sink needs.
 */
class UsbTuner internal constructor(private val port: Port, private val loop: Loop) : Tuner {

    constructor(context: Context, loop: Loop) : this(UsbPort(context.applicationContext, loop), loop)

    override var state = NONE
        private set
    override var listener: Tuner.Listener? = null

    private val operator = Operator(loop) {
        startAfresh("nothing comes from it")
        look()
    }

    private var isWanted = false
    private var cancelLook = {}

    /** When it is time for the next look. */
    private var lookAt = 0L

    /** The device the listener was asked about, as long as it is plugged in and nobody has searched again after a no. */
    private var asked: String? = null
    private var askedAt = 0L

    /** The device in use. */
    private var name: String? = null
    private var adapter: Adapter? = null
    private var cancelStart = {}

    /** How often the adapter has failed to start, and when it may try again. */
    private var failures = 0
    private var retryAt = 0L

    private val news = LinkedHashSet<Int>()
    override val newsOn: Set<Int> get() = news

    init {
        port.listener = object : Port.Listener {
            override fun plugged() {
                if (state == DENIED) return
                forgetFailures()
                look()
            }

            override fun unplugged(name: String) = this@UsbTuner.unplugged(name)
            override fun answered(name: String, allowed: Boolean) = this@UsbTuner.answered(name, allowed)
        }
    }

    override fun search() {
        isWanted = true
        forgetFailures()
        if (state == DENIED || state == ASKING && loop.now - askedAt > ANSWER) asked = null
        look()
    }

    override fun release() {
        isWanted = false
        cancelLook()
        asked = null
        news.clear()
        operator.stop()
        operator.stopScan()
        disconnect()
        change(NONE)
    }

    override fun tune(station: Station, spot: Spot, sink: Sink) {
        if (spot.khz != operator.khz) news.clear()
        operator.play(station, spot, sink)
    }

    override fun stop() = operator.stop()

    override fun scan(from: Int) {
        news.clear()
        operator.scan(from.coerceIn(Band.channels.indices))
    }

    override fun stopScan() = operator.stopScan()

    private fun look() {
        if (!isWanted) return
        val devices = port.devices()
        if (adapter != null && name !in devices) lose()
        // While the whole device sleeps, its clock goes on, but not the timers. The adapter may have been without power
        // then, and Android does not tell: it still answers, but it has forgotten everything.
        if (adapter != null && loop.now - lookAt > SLEEP) startAfresh("the device has slept")
        if (adapter == null) choose(devices)
        if (state != DENIED) lookLater(LOOK)
    }

    private fun lookLater(ms: Long) {
        cancelLook()
        if (!isWanted) return
        lookAt = loop.now + ms
        cancelLook = loop.later(ms) { look() }
    }

    private fun choose(devices: Map<String, Boolean>) {
        val device = devices.keys.filter { devices[it] == true }.minOrNull()
        when {
            !isWanted -> Unit
            devices.isEmpty() -> {
                asked = null
                forgetFailures()
                change(if (state == STARTING || state == READY || state == LOST) LOST else NONE)
            }
            device == null -> change(UNSUPPORTED)
            loop.now < retryAt -> Unit
            port.isAllowed(device) -> connect(device)
            device != asked -> {
                asked = device
                askedAt = loop.now
                port.ask(device)
                change(ASKING)
            }
        }
    }

    private fun answered(device: String, allowed: Boolean) {
        when {
            allowed -> look()
            device != asked || state != ASKING -> Unit
            // The question also goes away, as a no, when the adapter is unplugged.
            device in port.devices() -> change(DENIED)
            else -> look()
        }
    }

    private fun unplugged(device: String) {
        if (device == name) lose()
        if (device == asked) {
            asked = null
            if (state == DENIED) {
                isWanted = false
                change(NONE)
            }
        }
        look()
    }

    private fun connect(device: String) {
        asked = null
        name = device
        adapter = port.connect(device, Events())
        cancelStart = loop.later(START) { failed() }
        // Neither the fresh start of a stuck adapter nor another go with one that has failed for good is worth telling.
        if (state != READY && failures < ATTEMPTS) change(STARTING)
    }

    private fun disconnect() {
        cancelStart()
        operator.leave()
        adapter?.close()
        adapter = null
        name = null
    }

    /** An adapter that has just got its power may need a second go, and one that had too little of it a later one. */
    private fun failed() {
        disconnect()
        failures++
        val isHopeless = failures >= ATTEMPTS
        retryAt = loop.now + if (isHopeless) LONG_PAUSE else PAUSE
        change(if (isHopeless) UNSUPPORTED else STARTING)
        lookLater(PAUSE)
    }

    private fun forgetFailures() {
        failures = 0
        retryAt = 0
    }

    private fun lose() {
        disconnect()
        forgetFailures()
        endNews()
        change(LOST)
    }

    /** Puts the adapter away, the look that follows takes it up again. */
    private fun startAfresh(why: String) {
        Log.w("Welle", "DAB adapter: starting it afresh, $why")
        disconnect()
        endNews()
    }

    private fun endNews() {
        val open = news.toList()
        news.clear()
        for (sid in open) listener?.trafficNews(sid, false)
    }

    private fun change(state: TunerState) {
        if (state == this.state) return
        Log.i("Welle", "DAB adapter: $state")
        this.state = state
        listener?.tunerChanged(state)
    }

    private inner class Events : Adapter.Events {
        override fun ready() {
            if (operator.isAtWork) return operator.ready()
            val ready = adapter ?: return
            cancelStart()
            forgetFailures()
            change(READY)
            // What the listener has just done may have put this adapter away, and another one is not ready yet.
            if (adapter === ready) operator.start(ready)
        }

        override fun failed() = this@UsbTuner.failed()
        override fun started(programme: Programme) = operator.started(programme)
        override fun stopped(programme: Programme) = operator.stopped(programme)

        override fun scanning(index: Int) {
            if (!operator.isScanning) return
            operator.scanning(index)
            if (index < Band.channels.size) listener?.scanning(index) else listener?.scanDone()
        }

        override fun found(station: Station) {
            if (operator.isScanning) listener?.found(station)
        }

        override fun signal(level: Int) {
            operator.signal(level)
            if (operator.isPlaying) listener?.signal(level)
        }

        override fun trafficNews(sid: Int, on: Boolean) {
            val isNews = if (on) operator.isTuned && news.add(sid) else news.remove(sid)
            if (isNews) listener?.trafficNews(sid, on)
        }
    }

    private companion object {
        // All in milliseconds.

        /** How often it looks at what is plugged in. */
        const val LOOK = 4000L

        /** A look that is this late means that the device has slept. */
        const val SLEEP = 10_000L

        /** After this, Android's question must have got lost. */
        const val ANSWER = 60_000L

        const val START = 20_000L
        const val ATTEMPTS = 3
        const val PAUSE = 2000L
        const val LONG_PAUSE = 30_000L
    }
}
