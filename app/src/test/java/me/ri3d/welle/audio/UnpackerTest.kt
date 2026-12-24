package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnpackerTest {
    private val dab = Format(Codec.AAC_960, 48000, 2, sbr = true) // 40 ms, 1920 samples
    private val web = Format(Codec.MP3, 48000, 2) // 24 ms, 1152 samples
    private var now = 10_000L
    private val decoders = FakeDecoders()
    private val unpacker = Unpacker(decoders) { now }
    private val tape = Tape(600_000_000, 24_000_000)
    private val block = Block()

    /** Every frame has its number in it, and the sound of a frame is that number again and again. */
    private fun send(numbers: IntRange, format: Format = dab) {
        tape.format(format)
        for (n in numbers) tape.frame(FakeDecoders.frame(n))
    }

    /** Unpacks until nothing more comes, and returns the numbers that were heard, without repeats. */
    private fun hear(blocks: Int = Int.MAX_VALUE, patience: Int = 3000): List<Int> {
        val heard = ArrayList<Int>()
        var idle = 0
        var count = 0
        while (idle < patience / 10 && count < blocks) {
            if (unpacker.next(block, 10)) {
                idle = 0
                count++
                for (i in 0 until block.frames) {
                    val number = block.pcm[2 * i].toInt()
                    if (heard.lastOrNull() != number) heard += number
                }
            } else {
                idle++
                now += 10
            }
        }
        return heard
    }

    @Test
    fun `unpacks everything in order`() {
        send(1..100)
        unpacker.load(tape, 0)
        assertEquals((1..100).toList(), hear())
        assertTrue(unpacker.isAtEnd)
        send(101..110)
        assertEquals((101..110).toList(), hear())
        assertEquals(1, decoders.started)
        unpacker.release()
        assertEquals(1, decoders.released)
    }

    @Test
    fun `begins in the middle of a frame with a warm decoder`() {
        send(1..100)
        unpacker.load(tape, 2_010_000)
        assertTrue(unpacker.next(block, 10))
        assertEquals(2_010_000, block.timeUs)
        assertEquals(1440, block.frames)
        assertEquals(51, block.pcm[0].toInt())
        assertEquals("frames before were put in as well", 43, decoders.frames.first())
    }

    @Test
    fun `jumps without a new decoder`() {
        send(1..500)
        unpacker.load(tape, 0)
        assertEquals((1..50).toList(), hear(blocks = 50))
        unpacker.load(tape, 10_000_000)
        assertEquals((251..300).toList(), hear(blocks = 50))
        unpacker.load(tape, 1_000_000)
        assertEquals((26..60).toList(), hear(blocks = 35))
        assertEquals(1, decoders.started)
    }

    @Test
    fun `skips what is not wanted`() {
        send(1..200)
        unpacker.load(tape, 0)
        hear(blocks = 20)
        unpacker.skip(2_000_000)
        val heard = hear()
        val gap = heard.zipWithNext().single { (a, b) -> b != a + 1 }
        assertEquals("50 frames of 40 ms", 50, gap.second - gap.first - 1)
        assertEquals(200, heard.last())
    }

    @Test
    fun `changes the format in the middle`() {
        send(1..50)
        send(51..100, web)
        send(101..150)
        unpacker.load(tape, 0)
        assertEquals((1..150).toList(), hear())
        assertEquals(3, decoders.started)
        assertEquals(2, decoders.released)
    }

    @Test
    fun `a broken frame is all that is missing`() {
        decoders.breaks = setOf(30, 60, 61, 62)
        send(1..100)
        unpacker.load(tape, 0)
        hear(blocks = 1) // so that the decoder is known to work
        val heard = hear()
        assertEquals((1..100).toList() - setOf(30, 60, 61, 62) - 1, heard - 1)
        assertEquals("the decoder is still the first choice", "good", decoders.lineup(dab).best?.name)
    }

    @Test
    fun `a broken frame right at the start`() {
        decoders.breaks = setOf(1)
        send(1..100)
        unpacker.load(tape, 0)
        assertEquals((2..100).toList(), hear())
    }

    @Test
    fun `finds the decoder that works`() {
        for (bad in listOf("throws at start", "throws at once", "mute", "refuses", "silent")) {
            decoders.names = listOf(bad, "good")
            decoders.reset()
            val tape = Tape(600_000_000, 24_000_000)
            tape.format(dab)
            for (n in 1..200) tape.frame(FakeDecoders.frame(n))
            unpacker.load(tape, 0)
            val heard = hear(patience = 5000).filter { it != 0 }
            assertTrue("$bad: ${heard.firstOrNull()}", heard.first() in 1..80)
            assertEquals(bad, 200, heard.last())
            assertEquals(bad, "good", decoders.lineup(dab).best?.name)
            assertEquals(bad, decoders.started - 1, decoders.released)
            // The next station with this format does not lose any time.
            decoders.started = 0
            val next = Tape(600_000_000, 24_000_000)
            next.format(dab)
            for (n in 1..100) next.frame(FakeDecoders.frame(n))
            unpacker.load(next, 0)
            assertEquals((1..100).toList(), hear())
            assertEquals(1, decoders.started)
            unpacker.release()
        }
    }

    @Test
    fun `a decoder that swallows everything gets only a little`() {
        decoders.names = listOf("mute", "good")
        send(1..2000)
        unpacker.load(tape, 0)
        unpacker.next(block, 10)
        assertTrue("${decoders.frames.size}", decoders.frames.size in 25..60)
        assertEquals((1..2000).toList(), hear())
    }

    @Test
    fun `tells when there is no decoder at all`() {
        for (names in listOf(emptyList(), listOf("throws at once"), listOf("mute", "throws at start"))) {
            decoders.names = names
            decoders.reset()
            val tape = Tape(600_000_000, 24_000_000)
            tape.format(web)
            for (n in 1..200) tape.frame(FakeDecoders.frame(n))
            unpacker.load(tape, 0)
            val start = now
            while (!unpacker.isUndecodable && now < start + 60_000) {
                assertFalse(unpacker.next(block, 10))
                now += 10
            }
            assertTrue("$names", unpacker.isUndecodable)
            assertTrue("$names: ${now - start}", now - start < 7000)
            assertEquals(decoders.started, decoders.released)
            // Another format may work.
            decoders.names = listOf("good")
            tape.format(dab)
            for (n in 201..300) tape.frame(FakeDecoders.frame(n))
            assertEquals((201..300).toList(), hear())
            assertFalse(unpacker.isUndecodable)
            unpacker.release()
        }
    }

    @Test
    fun `one station that cannot be played among others that can`() {
        send(1..100, web)
        unpacker.load(tape, 0)
        hear()
        // Same format on paper, but nothing works.
        decoders.dead = true
        val broken = Tape(600_000_000, 24_000_000)
        broken.format(web)
        for (n in 1..200) broken.frame(FakeDecoders.frame(n))
        unpacker.load(broken, 0)
        val start = now
        while (!unpacker.isUndecodable && now < start + 60_000) {
            unpacker.next(block, 10)
            now += 10
        }
        assertTrue("${now - start}", unpacker.isUndecodable && now - start < 30_000)
        decoders.dead = false
        unpacker.load(tape, 0)
        assertFalse(unpacker.isUndecodable)
        assertEquals((1..100).toList(), hear())
    }

    @Test
    fun `a silent station is not given up`() {
        decoders.names = listOf("good", "other")
        tape.format(dab)
        repeat(500) { tape.frame(FakeDecoders.frame(0)) }
        unpacker.load(tape, 0)
        assertEquals(listOf(0), hear())
        assertFalse(unpacker.isUndecodable)
        send(1..100)
        assertEquals((1..100).toList(), hear())
    }

    @Test
    fun `a decoder that stops working is replaced`() {
        send(1..2000)
        unpacker.load(tape, 0)
        hear(blocks = 100)
        decoders.dead = true
        assertEquals(emptyList<Int>(), hear(blocks = 1, patience = 1000))
        repeat(20) {
            hear(blocks = 1, patience = 1000)
        }
        assertFalse("it worked before", unpacker.isUndecodable)
        decoders.dead = false
        val heard = hear(patience = 7000)
        assertTrue("${heard.first()}", heard.first() in 90..200)
        assertEquals(2000, heard.last())
    }

    @Test
    fun `an empty tape is not the fault of the decoder`() {
        decoders.names = listOf("slow")
        send(1..50)
        unpacker.load(tape, 0)
        assertEquals((1..50).toList(), hear(patience = 13_000))
        send(51..100)
        assertEquals((51..100).toList(), hear())
        assertEquals(1, decoders.started)
    }

    @Test
    fun `a pause is not the fault of the decoder`() {
        send(1..100)
        unpacker.load(tape, 0)
        hear(blocks = 10)
        now += 3_600_000
        assertEquals((11..100).toList(), hear())
        assertEquals(1, decoders.started)
    }
}
