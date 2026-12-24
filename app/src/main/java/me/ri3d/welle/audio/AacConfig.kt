package me.ri3d.welle.audio

/** Writes the AudioSpecificConfig of ISO 14496-3, which tells an AAC decoder what will come. */
internal object AacConfig {
    private val rates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

    private const val LOW_COMPLEXITY = 2
    private const val SBR = 5
    private const val PS = 29

    /**
     * For DAB+, where a frame has 960 samples. When [explicit], the extensions for the treble (SBR) and for
     * stereo out of one channel (PS) are named, so that the decoder has the final rate from the first frame on.
     * Otherwise only the core is described, and the decoder has to find the rest in the stream.
     */
    fun dab(format: Format, explicit: Boolean): ByteArray {
        val coreRate = if (format.sbr) format.rate / 2 else format.rate
        val coreChannels = if (format.ps) 1 else format.channels
        val bits = Bits()
        if (format.sbr && explicit) {
            bits.add(if (format.ps) PS else SBR, 5)
            bits.add(rates.indexOf(coreRate), 4)
            bits.add(coreChannels, 4)
            bits.add(rates.indexOf(format.rate), 4)
            bits.add(LOW_COMPLEXITY, 5)
        } else {
            bits.add(LOW_COMPLEXITY, 5)
            bits.add(rates.indexOf(coreRate), 4)
            bits.add(coreChannels, 4)
        }
        // 960 samples; does not depend on another coder; no extension.
        bits.add(0b100, 3)
        return bits.bytes()
    }

    /** For a frame with an ADTS header, which says the same in other words. */
    fun adts(frame: ByteArray, format: Format): ByteArray {
        val bits = Bits()
        bits.add((frame[2].toInt() shr 6 and 3) + 1, 5)
        bits.add(rates.indexOf(format.rate), 4)
        bits.add(if (format.channels == 8) 7 else format.channels, 4)
        bits.add(0b000, 3)
        return bits.bytes()
    }

    private class Bits {
        private var value = 0L
        private var count = 0

        fun add(number: Int, bits: Int) {
            value = value shl bits or number.toLong()
            count += bits
        }

        fun bytes(): ByteArray {
            val size = (count + 7) / 8
            val all = value shl size * 8 - count
            return ByteArray(size) { (all shr 8 * (size - 1 - it)).toByte() }
        }
    }
}
