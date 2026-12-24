package me.ri3d.welle.net

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.FrameHeader

/** Gets to know a stream from its frames. */
internal class Gauge {
    private var beganAt = 0L
    private var frames = 0
    private var least = Int.MAX_VALUE
    private var most = 0
    private var sum = 0L
    private lateinit var last: FrameHeader.Info

    fun add(info: FrameHeader.Info, now: Long) {
        if (frames++ == 0) beganAt = now
        least = minOf(least, info.kbps)
        most = maxOf(most, info.kbps)
        sum += info.kbps
        last = info
    }

    /** Null until there are enough frames. [declared] is the bit rate that the server claims. */
    fun info(now: Long, declared: Int?, isPlus: Boolean): StreamInfo? {
        val isEven = least == most
        val enough = if (isEven || declared != null) 25 else 100
        if (frames < enough && now - beganAt < 1500) return null
        val codec = when (last.format.codec) {
            Codec.MP3 -> "MP3"
            Codec.MP2 -> "MP2"
            // Nearly always the frames carry only the lower half of the tones, and the decoder adds the rest.
            else -> if (isPlus || last.format.rate <= 24_000) "AAC+" else "AAC"
        }
        return StreamInfo(codec, if (isEven) most else Rates.round(declared ?: (sum / frames).toInt()))
    }
}
