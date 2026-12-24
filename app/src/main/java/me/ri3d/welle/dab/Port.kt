package me.ri3d.welle.dab

import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** The USB of the device, as far as the tuner needs it. For the main thread. */
internal interface Port {
    var listener: Listener?

    /** The names of everything with the USB number of the adapter, and whether it is also built like one. */
    fun devices(): Map<String, Boolean>
    fun isAllowed(name: String): Boolean

    /** Has Android ask the listener whether Welle may use it. The answer comes to [Listener.answered]. */
    fun ask(name: String)

    /** Starts the adapter. [events] tell how that turns out. */
    fun connect(name: String, events: Adapter.Events): Adapter

    interface Listener {
        /** Something was plugged in. */
        fun plugged()
        fun unplugged(name: String)
        fun answered(name: String, allowed: Boolean)
    }
}

/** An adapter in use. For the main thread, where its [Events] arrive, too. */
internal interface Adapter {
    /** Plays a station, instead of another one if need be. */
    fun play(station: Station, spot: Spot, programme: Programme)

    /** Ends the station; [Events.stopped] tells when that is done. */
    fun stop()

    /** Scans from an entry of the channel table to the end. */
    fun scan(from: Int)

    /** Ends the scan early; [Events.ready] tells when that is done. */
    fun stopScan()

    /** Tunes to a channel once more and reads again what is on it. The station goes on afterwards. */
    fun retune(khz: Int)

    /** Lets go of the device. Nothing is told after this. */
    fun close()

    interface Events {
        /** It takes commands: after the start and after every scan. */
        fun ready()

        /** It cannot be opened, or does not answer like the DAB adapter. */
        fun failed()

        /** Also when a station goes on after what is on the channel was read again. */
        fun started(programme: Programme)
        fun stopped(programme: Programme)

        /** The scan listens to this entry of the channel table; the number of entries when it is through. */
        fun scanning(index: Int)
        fun found(station: Station)

        /** 0 without reception, else 1 (weak) to 4 (strong). About once a second. */
        fun signal(level: Int)

        /** Station [sid] starts or ends traffic news for those who hear the playing one. */
        fun trafficNews(sid: Int, on: Boolean)
    }
}
