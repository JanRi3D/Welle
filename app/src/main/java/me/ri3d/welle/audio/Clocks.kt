package me.ri3d.welle.audio

/** Android counts the frames it played in 32 bits, which overflow after 25 hours. This goes on counting. */
internal class PlayedFrames {
    private var last = 0
    var total = 0L
        private set

    /** Takes a new reading. One that is behind the last one is a mistake of the device and changes nothing. */
    fun read(position: Int): Long {
        val step = position - last
        if (step > 0) {
            total += step
            last = position
        }
        return total
    }
}

/** Remembers which time on the tape was written to which frame of the speaker. */
internal class Marks {
    private val frames = LongArray(SIZE)
    private val times = LongArray(SIZE)
    private var count = 0L

    fun clear() {
        count = 0
    }

    fun add(frame: Long, timeUs: Long) {
        val i = (count++ % SIZE).toInt()
        frames[i] = frame
        times[i] = timeUs
    }

    /** The time on the tape of a frame, or null when nothing was written yet. */
    fun timeAt(frame: Long, rate: Int): Long? {
        if (count == 0L) return null
        var n = count - 1
        while (n > 0 && n > count - SIZE && frames[(n % SIZE).toInt()] > frame) n--
        val i = (n % SIZE).toInt()
        return times[i] + (frame - frames[i]).coerceAtLeast(0) * 1_000_000 / rate
    }

    private companion object {
        /** More blocks than the buffer of a speaker can hold. */
        const val SIZE = 256
    }
}

/**
 * Tells which time on the tape comes out of a decoder. What goes in gets the time of a clock that only runs
 * forward, wherever on the tape it comes from, and the decoder passes that time on.
 */
internal class DecoderClock {
    private val clocks = LongArray(SIZE)
    private val times = LongArray(SIZE)
    private var count = 0L
    private var last = -1L
    private var expected = 0L
    private var stale = 0L

    /** The time to give to the decoder along with the next frame. */
    var next = 0L
        private set

    /** The decoder has taken a frame that lies at [tapeUs]. */
    fun put(tapeUs: Long, frameUs: Long) {
        val i = (count++ % SIZE).toInt()
        clocks[i] = next
        times[i] = tapeUs
        next += frameUs
    }

    /** What went in so far is of no use when it comes out. */
    fun forget() {
        stale = next
    }

    /** The time on the tape of a block that the decoder says is from [clockUs], or null if it is to be forgotten. */
    fun take(clockUs: Long, lengthUs: Long): Long? {
        // Some decoders do not pass the time on. Then the length of what came out has to do.
        val clock = if (clockUs in last + 1..next) clockUs else minOf(expected, next)
        last = clock
        expected = clock + lengthUs
        if (count == 0L) return null
        var n = count - 1
        while (n > 0 && n > count - SIZE && clocks[(n % SIZE).toInt()] > clock + SLACK) n--
        val i = (n % SIZE).toInt()
        return if (clocks[i] < stale) null else times[i] + maxOf(0, clock - clocks[i])
    }

    private companion object {
        /** More frames than any decoder keeps to itself. */
        const val SIZE = 256

        /** For decoders that round. */
        const val SLACK = 1000L
    }
}
