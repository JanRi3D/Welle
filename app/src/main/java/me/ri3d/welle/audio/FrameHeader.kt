package me.ri3d.welle.audio

/** Reads the header at the start of a packed frame: MPEG audio Layer II and III, and AAC with ADTS. */
object FrameHeader {
    /**
     * What a header says. [size] is the whole frame in bytes, with its header. [kbps] is the bit rate;
     * an ADTS header has none, so for AAC it is worked out from this one frame and differs from frame to frame.
     */
    class Info(val format: Format, val size: Int, val kbps: Int)

    /** The bytes of the longest header, so that a reader knows how many it has to have. */
    const val LENGTH = 7

    private val adtsRates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
    private val mpegRates = intArrayOf(44100, 48000, 32000)
    private val layer2 = intArrayOf(32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
    private val layer3 = intArrayOf(32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val lowRates = intArrayOf(8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)

    /** Null if no valid header starts at this place. The frame itself need not be there yet. */
    fun read(data: ByteArray, at: Int): Info? {
        if (at < 0 || at + 4 > data.size) return null
        if (data[at].toInt() and 0xff != 0xff) return null
        val second = data[at + 1].toInt() and 0xff
        return when {
            second and 0xf6 == 0xf0 -> adts(data, at)
            second and 0xe0 == 0xe0 -> mpeg(data, at)
            else -> null
        }
    }

    private fun adts(data: ByteArray, at: Int): Info? {
        if (at + LENGTH > data.size) return null
        val rate = adtsRates.getOrNull(data[at + 2].toInt() shr 2 and 15) ?: return null
        val layout = (data[at + 2].toInt() and 1 shl 2) or (data[at + 3].toInt() shr 6 and 3)
        val size = (data[at + 3].toInt() and 3 shl 11) or (data[at + 4].toInt() and 0xff shl 3) or (data[at + 5].toInt() shr 5 and 7)
        val header = if (data[at + 1].toInt() and 1 == 0) 9 else 7
        // Several blocks behind one header are allowed, but no station sends them and no decoder here takes them.
        if (size <= header || data[at + 6].toInt() and 3 != 0) return null
        val channels = when (layout) {
            0 -> 2 // described inside the frame; whoever does that means stereo
            7 -> 8
            else -> layout
        }
        val kbps = (size * 8L * rate / 1024 + 500) / 1000
        return Info(Format(Codec.AAC, rate, channels), size, kbps.toInt())
    }

    private fun mpeg(data: ByteArray, at: Int): Info? {
        val head = data[at + 1].toInt()
        val divider = when (head shr 3 and 3) {
            3 -> 1 // MPEG-1
            2 -> 2 // MPEG-2
            0 -> 4 // MPEG-2.5
            else -> return null
        }
        val codec = when (head shr 1 and 3) {
            2 -> Codec.MP2
            1 -> Codec.MP3
            else -> return null
        }
        if (codec == Codec.MP2 && divider == 4) return null
        val third = data[at + 2].toInt()
        val rate = (mpegRates.getOrNull(third shr 2 and 3) ?: return null) / divider
        val table = if (divider > 1) lowRates else if (codec == Codec.MP2) layer2 else layer3
        val kbps = table.getOrNull((third shr 4 and 15) - 1) ?: return null
        val slots = if (codec == Codec.MP3 && divider > 1) 72_000 else 144_000
        val size = slots * kbps / rate + (third shr 1 and 1)
        val channels = if (data[at + 3].toInt() shr 6 and 3 == 3) 1 else 2
        return Info(Format(codec, rate, channels), size, kbps)
    }
}
