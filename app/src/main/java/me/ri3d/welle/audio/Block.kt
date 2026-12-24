package me.ri3d.welle.audio

/** A piece of unpacked sound: 16 bit and two channels, left and right in turn. Used again and again. */
internal class Block {
    var pcm = ShortArray(2 * 2048)
        private set
    var frames = 0
    var rate = 0

    /** The time the decoder says it has. */
    var clockUs = 0L

    /** Where on the tape it begins. */
    var timeUs = 0L

    val lengthUs get() = frames * 1_000_000L / rate

    /** Makes room. What was in it is lost. */
    fun reserve(frames: Int) {
        if (pcm.size < 2 * frames) pcm = ShortArray(2 * frames)
    }

    /** Takes the first [count] frames away. */
    fun cut(count: Int) {
        System.arraycopy(pcm, 2 * count, pcm, 0, 2 * (frames - count))
        timeUs += count * 1_000_000L / rate
        frames -= count
    }

    /** Makes two channels out of what came from a decoder with any number of them, and a rate that Android 4 can play. */
    fun arrange(channels: Int) {
        if (channels == 1) spread() else if (channels > 2) mix(channels)
        while (rate > FASTEST) halve()
    }

    private fun spread() {
        for (i in frames - 1 downTo 0) {
            val sample = pcm[i]
            pcm[2 * i] = sample
            pcm[2 * i + 1] = sample
        }
    }

    /** First come left and right, then the middle and the bass, then more of left and right. Four are left and right twice. */
    private fun mix(channels: Int) {
        val hasMiddle = channels != 4
        val more = if (channels >= 6) 4 else if (hasMiddle) 3 else 2
        for (i in 0 until frames) {
            val at = i * channels
            val middle = if (hasMiddle) pcm[at + 2] * PART else 0f
            var left = pcm[at] + middle
            var right = pcm[at + 1] + middle
            for (n in at + more until at + channels - 1 step 2) {
                left += pcm[n] * PART
                right += pcm[n + 1] * PART
            }
            pcm[2 * i] = (left / 2).toInt().coerceIn(-32768, 32767).toShort()
            pcm[2 * i + 1] = (right / 2).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun halve() {
        frames /= 2
        rate /= 2
        for (i in 0 until 2 * frames) {
            val at = 2 * i - (i and 1)
            pcm[i] = ((pcm[at] + pcm[at + 2]) shr 1).toShort()
        }
    }

    /** Not a single sound. */
    val isEmpty: Boolean
        get() {
            for (i in 0 until 2 * frames) if (pcm[i].toInt() != 0) return false
            return true
        }

    /** The mean square, 1 being the loudest there can be. Looks at a part only, which is near enough. */
    val power: Float
        get() {
            var sum = 0f
            var i = 0
            while (i < 2 * frames) {
                val sample = pcm[i] * (1f / 32768)
                sum += sample * sample
                i += 7
            }
            return sum * 7 / (2 * frames).coerceAtLeast(1)
        }

    private companion object {
        const val FASTEST = 48000

        /** Two speakers that say the same are as loud as one that says it with this much more. */
        const val PART = 0.707f
    }
}
