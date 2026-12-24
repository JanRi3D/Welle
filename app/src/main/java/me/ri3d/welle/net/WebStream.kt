package me.ri3d.welle.net

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.Quality

/** What a web station sends, for the technical details: "MP3 128 kbps". */
data class StreamInfo(val codec: String, val kbps: Int) {
    override fun toString() = if (kbps > 0) "$codec $kbps kbps" else codec
}

/**
 * Loads a web station and fills a [Sink] with it. Playlists (M3U, PLS) and HLS are followed, and song
 * titles in the stream become texts.
 *
 * All calls come from the main thread, and [Listener] is called there.
 */
interface WebStream {
    /** Closes what was open and connects to another address. */
    fun open(url: String, quality: Quality, sink: Sink, listener: Listener)
    fun close()

    /** While true nothing is loaded, because a paused listener has a full memory. False connects again. */
    var hold: Boolean

    interface Listener {
        fun connected(info: StreamInfo)

        /** The connection broke; it is being restored. */
        fun lost()

        /** It does not answer, or what it sends is no radio. It has stopped trying. */
        fun failed()

        /** Bytes that came over the network since the last call, about once a second. */
        fun loaded(bytes: Long)
    }
}
