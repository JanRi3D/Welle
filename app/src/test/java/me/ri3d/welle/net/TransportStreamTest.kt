package me.ri3d.welle.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class TransportStreamTest {
    private val sound = ByteArrayOutputStream()
    private val tags = ArrayList<ByteArray>()
    private val reader = TransportStream({ tags += it }, sound::write)
    private val frames = Made.join(List(8) { Made.aac(it) })

    private fun read(stream: ByteArray, step: Int = stream.size): ByteArray {
        sound.reset()
        for (at in stream.indices step step) reader.add(stream, at, minOf(step, stream.size - at))
        return sound.toByteArray()
    }

    @Test fun takesTheSoundOut() {
        val stream = Made.join(
            Made.packet(0x1fff, false, ByteArray(184) { -1 }),
            Made.pat(0x100), Made.pmt(0x100, 0x1b to 0x101, 0x0f to 0x1102, 0x03 to 0x103),
            Made.pes(0x101, ByteArray(3000) { 1 }), Made.pes(0x1102, frames.copyOfRange(0, 1000)),
            Made.pes(0x103, ByteArray(500) { 2 }), Made.pes(0x1102, frames.copyOfRange(1000, frames.size), stamp = 10),
        )
        for (step in listOf(1, 100, 188, 1000, stream.size)) assertArrayEquals("$step", frames, read(stream, step))
        assertFalse(reader.isForeign)
    }

    @Test fun goesOnInTheNextFile() {
        val table = Made.join(Made.pat(0x20), Made.pmt(0x20, 0x04 to 0x21))
        val part = Made.pes(0x21, frames)
        assertArrayEquals(frames, read(Made.join(table, part, ByteArray(60) { 0x47 })))
        reader.begin()
        assertArrayEquals(frames, read(Made.join(table, part)))
    }

    @Test fun findsBackIntoStep() {
        val stream = Made.join(Made.bytes(1, 2, 3), Made.pat(0x20), Made.bytes(9, 9), Made.pmt(0x20, 0x0f to 0x21), Made.pes(0x21, frames))
        assertArrayEquals(frames, read(stream))
    }

    @Test fun readsTagsBesideTheSound() {
        val song = Made.tag("TIT2" to Made.utf8("Title"), "PRIV" to ByteArray(400))
        read(
            Made.join(
                Made.pat(0x20), Made.pmt(0x20, 0x15 to 0x22, 0x0f to 0x21), Made.pes(0x22, song), Made.pes(0x21, frames),
                Made.pes(0x22, ByteArray(100)), Made.pes(0x22, song),
            ),
        )
        assertEquals(2, tags.size)
        for (tag in tags) assertArrayEquals(song, tag)
    }

    @Test fun readsATableInSeveralPackets() {
        val whole = Made.pmt(0x20, *Array(20) { (if (it == 19) 0x0f else 0x1b) to 0x30 + it }.take(11).toTypedArray())
        assertEquals(188, whole.size)
        // A table that is longer than a packet, and whose end stands in the packet where the next one begins.
        val streams = (0 until 30).flatMap { listOf(if (it == 29) 0x0f else 0x1b, 0xe0, 0x30 + it, 0xf0, 3, 9, 1, 7) }
        val size = 9 + streams.size + 4
        val table = Made.join(Made.bytes(2, 0xb0 or (size shr 8), size, 0, 1, 0xc1, 0, 0, 0xe1, 0, 0xf0, 0), Made.bytes(*streams.toIntArray()), ByteArray(4))
        val first = Made.packet(0x20, true, Made.join(Made.bytes(0), table.copyOfRange(0, 183)))
        val rest = table.copyOfRange(183, table.size)
        val second = Made.packet(0x20, true, Made.join(Made.bytes(rest.size), rest, table.copyOfRange(0, 20)))
        assertArrayEquals(frames, read(Made.join(Made.pat(0x20), first, second, Made.pes(0x30 + 29, frames))))
    }

    @Test fun knowsForeignSound() {
        read(Made.join(Made.pat(0x20), Made.pmt(0x20, 0x81 to 0x21)))
        assertTrue(reader.isForeign)
        read(Made.join(Made.pat(0x20), Made.pmt(0x20, 0x81 to 0x21, 0x0f to 0x22)))
        assertFalse(reader.isForeign)
    }

    @Test fun survivesRubbish() {
        val stream = Made.join(Made.pat(0x20), Made.pmt(0x20, 0x0f to 0x21), Made.pes(0x21, frames))
        val random = java.util.Random(1)
        repeat(300) {
            val damaged = stream.clone()
            repeat(20) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
            read(damaged)
        }
    }
}
