package me.ri3d.welle.net

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Streams made up for the tests. */
internal object Made {
    /** 128 kbps at 44100 Hz, 417 bytes. [mark] tells frames apart. */
    fun mp3(mark: Int) = frame(417, mark, 0xff, 0xfb, 0x90, 0x44)

    /** 192 kbps at 48000 Hz, 576 bytes. */
    fun mp2(mark: Int) = frame(576, mark, 0xff, 0xfd, 0xa4, 0x04)

    /** AAC in stereo at 44100 Hz, or at 22050 Hz with [rate] 7. */
    fun aac(mark: Int, size: Int = 372, rate: Int = 4) = frame(
        size, mark, 0xff, 0xf1, 0x40 or (rate shl 2), 0x80 or (size shr 11), size shr 3 and 0xff, (size and 7 shl 5) or 0x1f, 0xfc,
    )

    private fun frame(size: Int, mark: Int, vararg header: Int) = ByteArray(size) { i ->
        when (i) {
            in header.indices -> header[i]
            header.size -> mark shr 7 and 0x7f
            header.size + 1 -> mark and 0x7f
            else -> i * 7 + mark and 0x7f
        }.toByte()
    }

    /** The mark of a frame. */
    fun mark(frame: ByteArray): Int = (if (frame[1].toInt() and 0x06 == 0) 7 else 4).let { (frame[it].toInt() shl 7) or frame[it + 1].toInt() }

    fun join(parts: Iterable<ByteArray>): ByteArray = ByteArrayOutputStream().also { out -> parts.forEach(out::write) }.toByteArray()
    fun join(vararg parts: ByteArray) = join(parts.asList())
    fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    fun int(value: Int) = bytes(value shr 24, value shr 16, value shr 8, value)

    /** Never gives more than [most] bytes at once. */
    class Drops(bytes: ByteArray, private val most: Int) : InputStream() {
        private val all = ByteArrayInputStream(bytes)
        override fun read() = all.read()
        override fun read(into: ByteArray, at: Int, count: Int) = all.read(into, at, minOf(most, count))
    }

    /** An ID3 tag of version 2.4, or 2.3. */
    fun tag(vararg fields: Pair<String, ByteArray>, version: Int = 4, before: ByteArray = ByteArray(0), flags: Int = 0): ByteArray {
        val inside = join(listOf(before) + fields.map { (name, value) ->
            join(name.toByteArray(), if (version == 4) sevens(value.size) else int(value.size), bytes(0, 0), value)
        } + ByteArray(20))
        return join("ID3".toByteArray(), bytes(version, 0, flags), sevens(inside.size), inside)
    }

    fun utf8(text: String) = join(bytes(3), text.toByteArray())
    fun sevens(value: Int) = bytes(value shr 21 and 0x7f, value shr 14 and 0x7f, value shr 7 and 0x7f, value and 0x7f)

    // MPEG transport stream

    fun packet(pid: Int, starts: Boolean, payload: ByteArray): ByteArray {
        val room = 184 - payload.size
        val head = bytes(0x47, (if (starts) 0x40 else 0) or (pid shr 8), pid, if (room == 0) 0x10 else 0x30)
        val filling = if (room == 0) ByteArray(0) else ByteArray(room) { i -> if (i == 0) (room - 1).toByte() else if (i == 1) 0 else -1 }
        return join(head, filling, payload)
    }

    private fun table(id: Int, vararg body: Int): ByteArray {
        val size = 5 + body.size + 4
        return join(bytes(0, id, 0xb0 or (size shr 8), size, 0, 1, 0xc1, 0, 0), bytes(*body), ByteArray(4))
    }

    fun pat(pid: Int) = packet(0, true, table(0, 0, 0, 0xe0, 0x10, 0, 1, 0xe0 or (pid shr 8), pid))

    /** [streams] are pairs of type and PID; each gets a descriptor to be skipped. */
    fun pmt(pid: Int, vararg streams: Pair<Int, Int>) = packet(
        pid, true,
        table(2, 0xe1, 0, 0xf0, 2, 5, 0, *streams.flatMap { (type, to) -> listOf(type, 0xe0 or (to shr 8), to, 0xf0, 3, 9, 1, 7) }.toIntArray()),
    )

    /** One part of a stream, cut into packets. */
    fun pes(pid: Int, data: ByteArray, stamp: Int = 5): ByteArray {
        val all = join(bytes(0, 0, 1, 0xc0, 0, 0, 0x80, 0x80, stamp), ByteArray(stamp) { 0x21 }, data)
        return join(all.asList().chunked(184).mapIndexed { i, part -> packet(pid, i == 0, part.toByteArray()) })
    }

    // Fragmented MP4

    fun box(type: String, vararg inside: ByteArray) = join(inside.asList()).let { join(int(it.size + 8), type.toByteArray(), it) }

    /** The start of a file with a film track 1 and a sound track 2. [config] is what the decoder gets. */
    fun moov(config: ByteArray = bytes(0x12, 0x10), kind: String = "mp4a", usualSize: Int = 0): ByteArray {
        val decoder = join(bytes(5, config.size), config)
        val description = join(bytes(4, 0x80, 0x80, 0x80, 13 + decoder.size, 0x40, 0x15), ByteArray(11), decoder)
        val esds = box("esds", int(0), join(bytes(3, 0x80, 0x80, 0x80, 3 + description.size, 0, 2, 0), description))
        val entry = box(kind, ByteArray(28), box("btrt", ByteArray(12)), esds)
        fun track(id: Int, handler: String, vararg entries: ByteArray) = box(
            "trak",
            box("tkhd", int(0), int(0), int(0), int(id), ByteArray(68)),
            box("mdia", box("hdlr", int(0), int(0), handler.toByteArray(), ByteArray(13)), box("minf", box("stbl", box("stsd", int(0), int(1), *entries)))),
        )
        return join(
            box("ftyp", ByteArray(8)),
            box(
                "moov", box("mvhd", ByteArray(100)), track(1, "vide", box("avc1", ByteArray(78))), track(2, "soun", entry),
                box("mvex", box("trex", int(0), int(1), int(1), int(0), int(9), int(0)), box("trex", int(0), int(2), int(1), int(1024), int(usualSize), int(0))),
            ),
        )
    }

    /** A fragment with some film before the frames of the sound. */
    fun fragment(frames: List<ByteArray>, withSizes: Boolean = true): ByteArray {
        val film = ByteArray(500) { -1 }
        fun moof(at: Int) = box(
            "moof", box("mfhd", int(0), int(1)),
            box("traf", box("tfhd", int(0x20000), int(1)), box("trun", int(0x201), int(1), int(at), int(film.size))),
            box(
                "traf", box("tfhd", int(0x20000), int(2)),
                if (withSizes) box("trun", int(0x301), int(frames.size), int(at + film.size), *frames.map { join(int(1024), int(it.size)) }.toTypedArray())
                else box("trun", int(1), int(frames.size), int(at + film.size)),
            ),
        )
        return join(box("styp", ByteArray(4)), moof(moof(0).size + 8), box("mdat", film, join(frames)))
    }
}
