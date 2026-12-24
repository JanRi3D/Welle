package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TapeTest {
    /** 40 ms a frame. */
    private val dab = Format(Codec.AAC_960, 48000, 2, sbr = true)
    private val slow = Format(Codec.AAC_960, 32000, 2, sbr = true)
    private val reader = Tape.Reader()

    private fun Tape.add(number: Int, size: Int = 200) = frame(ByteArray(size) { number.toByte() })

    private fun Tape.next(): Int? = if (read(reader)) reader.frame[0].toInt() and 0xff else null

    @Test
    fun `gives back what was put in`() {
        val tape = Tape(60_000_000, 1_000_000)
        assertNull(tape.next())
        tape.frame(ByteArray(10))
        assertEquals("a frame without a format is of no use", 0, tape.endUs)
        tape.format(dab)
        for (i in 0 until 100) tape.add(i, 100 + i)
        assertEquals(4_000_000, tape.endUs)
        for (i in 0 until 100) {
            assertEquals(i, tape.next())
            assertEquals(100 + i, reader.size)
            assertEquals(i * 40_000L, reader.timeUs)
            assertEquals(dab, reader.format)
        }
        assertNull(tape.next())
        tape.add(77)
        assertEquals("a reader at the end goes on when something comes", 77, tape.next())
    }

    @Test
    fun `takes frames of any size`() {
        val tape = Tape(600_000_000, 4_000_000)
        tape.format(Format(Codec.MP3, 44100, 2))
        val sizes = List(500) { 1 + it * 7919 % 9000 }
        for (size in sizes) tape.frame(ByteArray(size) { size.toByte() })
        tape.frame(ByteArray(0))
        tape.frame(ByteArray(40_000))
        for (size in sizes) {
            assertTrue(tape.read(reader))
            assertEquals(size, reader.size)
            assertEquals(size.toByte(), reader.frame[size - 1])
        }
        assertFalse(tape.read(reader))
    }

    @Test
    fun `forgets the oldest after the time it may hold`() {
        val tape = Tape(60_000_000, 24_000_000)
        tape.format(dab)
        repeat(25 * 600) { tape.add(it) }
        assertEquals(600_000_000, tape.endUs)
        val held = tape.endUs - tape.oldestUs
        // One piece more at the most.
        assertTrue("$held", held in 60_000_000..60_000_000 + 2 * (Tape.PIECE / 202 + 1) * 40_000)
        tape.seek(reader, 0)
        assertTrue(tape.read(reader))
        assertEquals(tape.oldestUs, reader.timeUs)
    }

    @Test
    fun `never uses more memory than it may`() {
        val limit = 10 * Tape.PIECE
        val tape = Tape(Long.MAX_VALUE / 2, limit)
        tape.format(dab)
        repeat(50_000) { tape.add(it, 1000) }
        val held = (tape.endUs - tape.oldestUs) / 40_000 * 1000
        assertTrue("$held", held <= limit && held > limit * 8 / 10)
        // Slides count as well.
        for (i in 0 until 40) {
            tape.slide(Slide(ByteArray(20_000), i.toLong()))
            repeat(8) { tape.add(it, 1000) }
        }
        val sound = (tape.endUs - tape.oldestUs) / 40_000 * 1000
        val slides = (0 until 40).count { n -> (tape.oldestUs..tape.endUs step 40_000).any { tape.slideAt(it)?.id == n.toLong() } } * 20_000
        assertTrue("$sound + $slides", sound + slides <= limit + 2 * Tape.PIECE)
    }

    @Test
    fun `a reader whose place is gone moves along`() {
        val tape = Tape(10_000_000, 24_000_000)
        tape.format(dab)
        repeat(100) { tape.add(1) }
        assertEquals(1, tape.next())
        repeat(5000) { tape.add(2) }
        assertEquals(2, tape.next())
        assertEquals(tape.oldestUs, reader.timeUs)
        val after = reader.timeUs
        tape.next()
        assertEquals(after + 40_000, reader.timeUs)
    }

    @Test
    fun `finds any time`() {
        val tape = Tape(600_000_000, 24_000_000)
        tape.format(dab)
        repeat(1000) { tape.add(it) }
        for (time in longArrayOf(0, 39_999, 40_000, 7_654_321, 39_960_000)) {
            tape.seek(reader, time)
            assertEquals((time / 40_000 and 0xff).toInt(), tape.next())
            assertEquals(time / 40_000 * 40_000, reader.timeUs)
        }
        tape.seek(reader, -5)
        assertEquals(0, tape.next())
        tape.seek(reader, 40_000_000)
        assertNull(tape.next())
        tape.add(9)
        assertEquals(9, tape.next())
        Tape(1, 1).seek(reader, 5)
    }

    @Test
    fun `another format in the middle`() {
        val tape = Tape(600_000_000, 24_000_000)
        tape.format(dab)
        repeat(10) { tape.add(it) }
        tape.format(slow) // 60 ms
        repeat(10) { tape.add(100 + it) }
        tape.format(dab)
        tape.add(200)
        assertEquals(1_040_000, tape.endUs)
        repeat(9) { tape.next() }
        assertEquals(9, tape.next())
        assertEquals(dab, reader.format)
        assertEquals(100, tape.next())
        assertEquals(slow, reader.format)
        assertEquals(400_000, reader.timeUs)
        tape.seek(reader, 990_000)
        assertEquals(109, tape.next())
        assertEquals(200, tape.next())
        tape.seek(reader, 800_000, earlierUs = 300_000)
        assertEquals(101, tape.next())
        tape.seek(reader, 450_000, earlierUs = 300_000)
        assertEquals("the format before is of no use", 100, tape.next())
        tape.seek(reader, 400_000, earlierUs = 300_000)
        assertEquals(100, tape.next())
        tape.seek(reader, 200_000, earlierUs = 300_000)
        assertEquals(0, tape.next())
        assertEquals(dab, tape.formatAt(0))
        assertEquals(slow, tape.formatAt(400_000))
        assertEquals(dab, tape.formatAt(5_000_000))
    }

    @Test
    fun `the same format again changes nothing`() {
        val tape = Tape(600_000_000, 24_000_000)
        repeat(3000) {
            tape.format(dab.copy())
            tape.add(it)
        }
        // If every call began a new piece, most of them would be gone.
        assertEquals(0, tape.oldestUs)
    }

    @Test
    fun `texts and slides have their time`() {
        val tape = Tape(20_000_000, 24_000_000)
        tape.format(dab)
        assertNull(tape.textAt(0))
        val news = RadioText("News")
        val song = RadioText("Queen - Innuendo", "Innuendo", "Queen")
        tape.text(news)
        repeat(100) { tape.add(it) } // 4 s
        tape.text(news)
        tape.text(song)
        val cover = Slide(ByteArray(10), 1)
        tape.slide(cover)
        repeat(100) { tape.add(it) } // 8 s
        val logo = Slide(ByteArray(10), 2)
        tape.slide(logo)
        repeat(100) { tape.add(it) } // 12 s
        tape.slide(Slide(ByteArray(10), 1))
        assertEquals(news, tape.textAt(0))
        assertEquals(news, tape.textAt(3_999_999))
        assertEquals(song, tape.textAt(4_000_000))
        assertNull(tape.slideAt(3_000_000))
        assertSame(cover, tape.slideAt(7_000_000))
        assertSame(logo, tape.slideAt(9_000_000))
        assertSame("the same slide is not kept twice", cover, tape.slideAt(13_000_000))
        // What belongs to the oldest sound stays, however long ago it was sent.
        repeat(5000) { tape.add(it) }
        assertTrue(tape.oldestUs > 100_000_000)
        assertEquals(song, tape.textAt(tape.oldestUs))
        assertEquals(cover, tape.slideAt(tape.oldestUs))
    }

    @Test
    fun `records nothing while it is set aside`() {
        val tape = Tape(20_000_000, 24_000_000)
        tape.format(dab)
        tape.add(1)
        tape.isRecording = false
        tape.add(2)
        tape.text(RadioText("Traffic"))
        tape.format(slow)
        tape.isRecording = true
        tape.add(3)
        assertEquals(1, tape.next())
        assertEquals(3, tape.next())
        assertEquals("the format may have changed meanwhile", slow, reader.format)
        assertNull(tape.next())
        assertNull(tape.textAt(tape.endUs))
    }

    @Test
    fun `is empty and deaf after closing`() {
        val tape = Tape(20_000_000, 24_000_000)
        tape.format(dab)
        repeat(1000) { tape.add(1) }
        tape.text(RadioText("x"))
        tape.close()
        tape.add(1)
        tape.text(RadioText("y"))
        assertNull(tape.next())
        assertNull(tape.textAt(Long.MAX_VALUE))
        assertEquals(tape.endUs, tape.oldestUs)
    }

    @Test
    fun `knows when more would cost something`() {
        val tape = Tape(20_000_000, 24_000_000)
        tape.format(dab)
        repeat(25 * 10) { tape.add(1) }
        assertFalse(tape.isFullAt(0))
        repeat(25 * 25) { tape.add(1) }
        assertTrue(tape.isFullAt(0))
        assertFalse(tape.isFullAt(tape.endUs - 1_000_000))
        tape.forget(tape.endUs - 5_000_000)
        assertTrue(tape.endUs - tape.oldestUs >= 5_000_000)
        assertTrue(tape.endUs - tape.oldestUs < 5_000_000 + (Tape.PIECE / 202 + 1) * 40_000)
        assertFalse(tape.isFullAt(tape.oldestUs))
        assertTrue("already gone", tape.isFullAt(0))
    }

    @Test
    fun `one thread writes while another reads`() {
        val tape = Tape(2_000_000, 24_000_000)
        tape.format(dab)
        val writer = Thread {
            for (i in 0 until 60_000) tape.frame(ByteArray(20 + i % 300) { i.toByte() })
        }
        writer.start()
        var last = -1L
        var seen = 0
        while (writer.isAlive || last < tape.endUs - 40_000) {
            if (!tape.read(reader)) continue
            assertTrue(reader.timeUs > last)
            last = reader.timeUs
            val number = (last / 40_000).toInt()
            assertEquals(20 + number % 300, reader.size)
            assertEquals(number.toByte(), reader.frame[0])
            assertEquals(number.toByte(), reader.frame[reader.size - 1])
            seen++
        }
        assertTrue(seen > 100)
    }
}
