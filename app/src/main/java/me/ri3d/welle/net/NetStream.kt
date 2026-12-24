package me.ri3d.welle.net

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Quality
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicLong

/** Receives web stations by HTTP: MP3, AAC and MP2, bare or by HTTP Live Streaming. */
class NetStream internal constructor(
    private val http: Http,
    private val loop: Loop,
    private val networks: () -> Set<String>,
) : WebStream {
    constructor(http: Http, loop: Loop) : this(http, loop, ::addresses)

    private class Station(val url: String, val quality: Quality, val output: Output, val listener: WebStream.Listener)

    private val loaders = Loaders()

    /** Bytes that nobody has been told of. Those of a station that is closed go to the next. */
    private val count = AtomicLong()

    private var station: Station? = null
    private var link: Link? = null
    private var cancelTick: (() -> Unit)? = null
    private var cancelLimit: (() -> Unit)? = null

    override var hold = false
        set(value) {
            if (field == value) return
            field = value
            val station = station ?: return
            if (value) stop() else receive(station, isFirst = false)
        }

    override fun open(url: String, quality: Quality, sink: Sink, listener: WebStream.Listener) {
        close()
        val station = Station(url, quality, Output(sink), listener)
        this.station = station
        receive(station, isFirst = true)
        cancelLimit = loop.later(FIRST_LIMIT) { fail(station) }
    }

    override fun close() {
        stop()
        station = null
        hold = false
        cancelTick?.invoke()
        cancelTick = null
    }

    private fun receive(station: Station, isFirst: Boolean) {
        val link = Link(http, loop, count)
        this.link = link
        val events = events(station, link)
        loaders.start {
            link.run { Reception(station.url, station.quality, link, station.output, networks, isFirst, events).run() }
        }
        if (cancelTick == null) cancelTick = loop.later(TICK) { tick(station) }
    }

    private fun stop() {
        cancelLimit?.invoke()
        cancelLimit = null
        link?.stop()
        link = null
    }

    private fun fail(station: Station) {
        close()
        station.listener.failed()
    }

    private fun tick(station: Station) {
        val link = link
        link?.watch()
        // While it is on hold there is only a rest to tell.
        cancelTick = if (link == null) null else loop.later(TICK) { tick(station) }
        val bytes = count.getAndSet(0)
        if (bytes > 0) station.listener.loaded(bytes)
    }

    /** What the reception has to say, unless it is another one by the time the main thread hears it. */
    private fun events(station: Station, link: Link) = object : Reception.Events {
        override fun connected(info: StreamInfo) = tell {
            cancelLimit?.invoke()
            cancelLimit = null
            station.listener.connected(info)
        }

        override fun lost() = tell { station.listener.lost() }
        override fun failed() = tell { fail(station) }

        private fun tell(event: () -> Unit) = loop.post { if (this@NetStream.link === link) event() }
    }

    private companion object {
        const val TICK = 1000L
        const val FIRST_LIMIT = 20_000L

        /** The addresses of this device. When they change, there is another network. */
        fun addresses(): Set<String> = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filter { !it.isLinkLocalAddress }
                .mapNotNullTo(HashSet()) { it.hostAddress }
        } catch (e: Exception) {
            emptySet()
        }
    }
}
