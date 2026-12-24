package me.ri3d.welle.net

import java.io.ByteArrayOutputStream

/** Takes the sound out of an MPEG transport stream, and the ID3 tags that may come with it. */
internal class TransportStream(
    private val tag: (ByteArray) -> Unit,
    private val sound: (ByteArray, from: Int, count: Int) -> Unit,
) {
    private val packet = ByteArray(SIZE)
    private var filled = 0

    private val programmes = Table(::readProgrammes)
    private val streams = Table(::readStreams)
    private var streamsPid = NONE

    private val soundPart = Part { data, from, count -> sound(data, from, count) }
    private var soundPid = NONE
    private val tagPart = Part(::addToTag)
    private var tagPid = NONE
    private val tagBytes = ByteArrayOutputStream()
    private var tagSize = 0

    /** There is sound, but of a kind that has no frames we know. */
    var isForeign = false
        private set

    fun add(data: ByteArray, from: Int = 0, count: Int = data.size) {
        var at = from
        val end = from + count
        while (at < end) {
            if (filled == 0 && data[at] != SYNC) {
                at++ // out of step, so on to the next packet
                continue
            }
            val n = minOf(SIZE - filled, end - at)
            System.arraycopy(data, at, packet, filled, n)
            filled += n
            at += n
            if (filled == SIZE) {
                filled = 0
                readPacket()
            }
        }
    }

    /** A new file begins, and with it a new packet. */
    fun begin() {
        filled = 0
    }

    private fun readPacket() {
        if (packet[1] < 0) return // damaged on its way
        val starts = packet[1].toInt() and 0x40 != 0
        val at = when (packet[3].toInt() shr 4 and 3) {
            1 -> 4
            3 -> 5 + (packet[4].toInt() and 0xff)
            else -> return
        }
        if (at >= SIZE) return
        when (pid(packet, 1)) {
            0 -> programmes.add(packet, at, starts)
            streamsPid -> streams.add(packet, at, starts)
            soundPid -> soundPart.add(packet, at, starts)
            tagPid -> {
                if (starts) tagBytes.reset()
                if (starts) tagSize = 0
                tagPart.add(packet, at, starts)
            }
        }
    }

    private fun readProgrammes(table: ByteArray, end: Int) {
        for (at in 8..end - 4 step 4) {
            if (table[at].toInt() != 0 || table[at + 1].toInt() != 0) {
                streamsPid = pid(table, at + 2)
                return
            }
        }
    }

    private fun readStreams(table: ByteArray, end: Int) {
        if (end < 12 || table[0].toInt() != 2) return
        soundPid = NONE
        tagPid = NONE
        isForeign = false
        var at = 12 + (pid(table, 10) and 0xfff)
        while (at + 5 <= end) {
            when (table[at].toInt() and 0xff) {
                0x03, 0x04, 0x0f -> if (soundPid == NONE) soundPid = pid(table, at + 1)
                0x11, 0x1c, 0x81, 0x87 -> isForeign = true
                0x15 -> if (tagPid == NONE) tagPid = pid(table, at + 1)
            }
            at += 5 + (pid(table, at + 3) and 0xfff)
        }
        if (soundPid != NONE) isForeign = false
    }

    private fun addToTag(data: ByteArray, from: Int, count: Int) {
        if (tagSize < 0) return // it is there already, or it was none
        tagBytes.write(data, from, count)
        if (tagSize == 0 && tagBytes.size() >= Id3.HEADER) {
            tagSize = Id3.size(tagBytes.toByteArray(), 0).let { if (it in 1..TAG_LIMIT) it else -1 }
        }
        if (tagSize > 0 && tagBytes.size() >= tagSize) {
            tag(tagBytes.toByteArray().copyOf(tagSize))
            tagSize = -1
        }
    }

    /** A table that may be spread over several packets. [read] gets it with the end of its entries. */
    private class Table(private val read: (ByteArray, end: Int) -> Unit) {
        private val bytes = ByteArrayOutputStream()
        private var begun = false

        fun add(packet: ByteArray, from: Int, starts: Boolean) {
            if (!starts) return add(packet, from, SIZE)
            // The packet first says how many bytes still belong to the table before.
            val at = from + 1 + (packet[from].toInt() and 0xff)
            if (at > SIZE) return
            add(packet, from + 1, at)
            bytes.reset()
            begun = true
            add(packet, at, SIZE)
        }

        private fun add(packet: ByteArray, from: Int, to: Int) {
            if (!begun) return
            bytes.write(packet, from, to - from)
            if (bytes.size() < 3) return
            val table = bytes.toByteArray()
            val size = 3 + (pid(table, 1) and 0xfff)
            if (table.size < size) return
            begun = false
            read(table, size - 4) // without the checksum
        }
    }

    /** One of the streams in the programme, freed from the headers that divide it into parts. */
    private class Part(private val take: (ByteArray, from: Int, count: Int) -> Unit) {
        private val header = ByteArray(9)
        private var known = 0
        private var skip = 0
        private var begun = false

        fun add(packet: ByteArray, from: Int, starts: Boolean) {
            var at = from
            if (starts) {
                begun = true
                known = 0
            }
            while (begun && known < header.size && at < SIZE) {
                header[known++] = packet[at++]
                if (known < header.size) continue
                skip = header[8].toInt() and 0xff
                begun = header[0].toInt() == 0 && header[1].toInt() == 0 && header[2].toInt() == 1
            }
            if (!begun) return
            val skipped = minOf(skip, SIZE - at)
            skip -= skipped
            at += skipped
            if (at < SIZE) take(packet, at, SIZE - at)
        }
    }

    private companion object {
        const val SIZE = 188
        const val SYNC: Byte = 0x47
        const val NONE = -1
        const val TAG_LIMIT = 65_536

        /** The thirteen bits that name a stream; the lengths in the tables are packed the same way. */
        fun pid(data: ByteArray, at: Int) = (data[at].toInt() and 0x1f shl 8) or (data[at + 1].toInt() and 0xff)
    }
}
