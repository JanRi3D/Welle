package me.ri3d.welle.dab

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

enum class TunerState {
    /** No adapter is connected, as far as the last search knows. */
    NONE,

    /** Android asks whether Welle may use the adapter. */
    ASKING,
    DENIED,

    /** Something with the right USB number is there, but it does not answer like the DAB adapter. */
    UNSUPPORTED,
    STARTING,
    READY,

    /** It was unplugged while Welle ran. */
    LOST,
}

/**
 * The USB adapter that receives DAB and DAB+. It can either play one station or scan.
 *
 * All calls come from the main thread and return at once; [Listener] is called there, too. Only the
 * [Sink] is filled from another thread.
 */
interface Tuner {
    val state: TunerState
    var listener: Listener?

    /** The stations of the tuned ensemble whose traffic news have started and not ended, see [Listener.trafficNews]. */
    val newsOn: Set<Int>

    /** Looks for the adapter, asks for the permission if need be and starts it. Harmless when it runs already. */
    fun search()

    /** Lets go of the adapter, so that another app can use it. */
    fun release()

    /** Plays a station. The last call wins, however quickly they follow each other. */
    fun tune(station: Station, spot: Spot, sink: Sink)
    fun stop()

    /** Scans from an entry of [me.ri3d.welle.data.Band.channels] to the end. */
    fun scan(from: Int)

    /** Stops scanning. The channel it was at has to be scanned again. */
    fun stopScan()

    interface Listener {
        fun tunerChanged(state: TunerState)

        /** Reception of the tuned channel, about once a second. [level] is 0 (none) to 4 (strong). */
        fun signal(level: Int)

        /** The scan now listens to this entry of the channel table. */
        fun scanning(index: Int)

        /** An audio station that can be played; one with several components comes once. */
        fun found(station: Station)
        fun scanDone()

        /** In the tuned ensemble, a station [sid] starts or ends traffic news meant for listeners of the tuned one. */
        fun trafficNews(sid: Int, on: Boolean)
    }
}
