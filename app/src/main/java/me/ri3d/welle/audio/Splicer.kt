package me.ri3d.welle.audio

import java.util.zip.CRC32
import kotlin.math.max

/**
 * Joins what a new connection brings to what came before the old one broke. A web server begins with the last seconds
 * it has, and most of them are on the tape already. They are left out, so nobody hears them twice, and if there is
 * enough on the tape nobody notices the break at all.
 */
internal class Splicer(private val tape: Sink, private val now: () -> Long) : Sink {
    private var isClosed = false

    /** Checksums of the last frames that went to the tape, and how many there were in all. */
    private val sums = IntArray(SIZE)
    private var count = 0L

    /** Those before this one may come again and are not looked for. */
    private var first = 0L
    private val crc = CRC32()
    private var cameAt = 0L

    /** How many frames there were at the break. */
    private var end = 0L

    /** So many frames after the break may still be the first one that is known. */
    private var tries = 0

    /** Frames that are on the tape already if it goes on like this, and which one should come next. */
    private val held = ArrayList<ByteArray>()
    private var next = NONE

    /** Nothing more gets on the tape from here, because another source goes on with it. */
    @Synchronized
    fun close() {
        held.clear()
        isClosed = true
    }

    @Synchronized
    override fun text(text: RadioText) {
        if (!isClosed) tape.text(text)
    }

    @Synchronized
    override fun slide(slide: Slide) {
        if (!isClosed) tape.slide(slide)
    }

    @Synchronized
    override fun format(format: Format) {
        if (isClosed) return
        letGo()
        tape.format(format)
    }

    @Synchronized
    override fun startOver() {
        first = count
    }

    @Synchronized
    override fun frame(data: ByteArray) {
        if (isClosed) return
        val time = now()
        if (time - cameAt > BREAK) {
            held.clear()
            end = count
            tries = TRIES
        }
        cameAt = time
        val sum = sumOf(data)
        if (held.isNotEmpty() && sum != sums[(next % SIZE).toInt()]) letGo()
        if (held.isEmpty()) next = if (tries > 0) placeOf(sum).also { tries-- } else NONE
        if (next == NONE) return pass(data, sum)
        held.add(data)
        if (++next == end) {
            held.clear()
            tries = 0
        }
    }

    /** It did not go on like the frames before the break, so it was something else that began in the same way. */
    private fun letGo() {
        for (frame in held) pass(frame, sumOf(frame))
        held.clear()
    }

    private fun pass(data: ByteArray, sum: Int) {
        sums[(count++ % SIZE).toInt()] = sum
        tape.frame(data)
    }

    private fun sumOf(frame: ByteArray): Int {
        crc.reset()
        crc.update(frame)
        return crc.value.toInt()
    }

    /** Where a frame was before the break. Silence is packed the same way again and again and says nothing about that. */
    private fun placeOf(sum: Int): Long {
        var place = NONE
        for (n in max(first, count - SIZE) until end) if (sums[(n % SIZE).toInt()] == sum) {
            if (place != NONE) return NONE
            place = n
        }
        return place
    }

    private companion object {
        /** Almost a minute, which is more than web servers send at the beginning. */
        const val SIZE = 2048
        const val TRIES = 50

        /** A connection takes longer than this many ms to be made again. */
        const val BREAK = 800
        const val NONE = -1L
    }
}
