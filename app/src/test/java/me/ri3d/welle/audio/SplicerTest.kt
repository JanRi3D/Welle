package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplicerTest {
    private var now = 0L

    /** The numbers of the frames that arrived, 0 for silence, and a -1 for every format. */
    private val tape = ArrayList<Int>()
    private val splicer = Splicer(object : Sink {
        override fun format(format: Format) {
            tape += -1
        }

        override fun frame(data: ByteArray) {
            tape += (data[1].toInt() and 0xff shl 8) or (data[2].toInt() and 0xff)
        }

        override fun text(text: RadioText) = Unit
        override fun slide(slide: Slide) = Unit
    }) { now }

    private fun send(numbers: Iterable<Int>) {
        for (n in numbers) splicer.frame(byteArrayOf(9, (n shr 8).toByte(), n.toByte(), 7))
    }

    private fun live(numbers: Iterable<Int>) {
        for (n in numbers) {
            now += 26
            send(listOf(n))
        }
    }

    @Test
    fun `a new connection goes on where the old one broke`() {
        send(1..600)
        live(601..900)
        now += 3000
        send(400..1000)
        live(1001..1300)
        assertEquals((1..1300).toList(), tape)
        // And once more.
        now += 1500
        send(800..1350)
        assertEquals((1..1350).toList(), tape)
    }

    @Test
    fun `nothing is missing when the break was longer`() {
        live(1..500)
        now += 60_000
        send(2000..2600)
        assertEquals((1..500) + (2000..2600), tape)
    }

    @Test
    fun `the same jingle may come twice`() {
        live((1..900) + (300..500) + (901..950))
        assertEquals((1..900) + (300..500) + (901..950), tape)
        // Even right after a break it is not mistaken for the end of what came before.
        now += 5000
        live((300..500) + (951..990))
        assertEquals((1..900) + (300..500) + (901..950) + (300..500) + (951..990), tape)
    }

    @Test
    fun `silence is no place`() {
        live((1..100) + List(40) { 0 } + (101..200))
        now += 3000
        // The new connection begins somewhere in the silence.
        send(List(10) { 0 } + (101..300))
        assertEquals((1..100) + List(40) { 0 } + (101..200) + List(10) { 0 } + (201..300), tape)
        now += 3000
        send(List(300) { 0 })
        now += 3000
        send(List(300) { 0 })
        assertEquals(600, tape.takeLastWhile { it == 0 }.size)
    }

    @Test
    fun `the new connection may break as well`() {
        live(1..500)
        now += 2000
        send(300..400)
        now += 2000
        send(350..450)
        assertEquals((1..500).toList(), tape)
        now += 2000
        send(420..600)
        assertEquals((1..600).toList(), tape)
    }

    @Test
    fun `a damaged frame costs no more than what came before it`() {
        live(1..500)
        now += 2000
        send((300..320) + 7777 + (322..600))
        assertEquals((1..500) + (300..320) + 7777 + (501..600), tape)
    }

    @Test
    fun `after its end nothing more comes`() {
        live(1..100)
        now += 2000
        // These wait, because they are on the tape already.
        send(50..60)
        splicer.close()
        send(61..200)
        splicer.format(Format(Codec.MP3, 48000, 2))
        live(201..300)
        assertEquals((1..100).toList(), tape)
    }

    @Test
    fun `a format comes after the frames that waited`() {
        live(1..100)
        now += 2000
        send(50..60)
        splicer.format(Format(Codec.MP3, 48000, 2))
        send(200..210)
        assertEquals((1..100) + (50..60) + -1 + (200..210), tape)
    }

    @Test
    fun `a file is heard as often as it comes`() {
        repeat(3) {
            now += 2000
            send(1..60)
            // It comes no faster than it is heard.
            now += 1000
            send(61..100)
            splicer.startOver()
        }
        assertEquals((1..100) + (1..100) + (1..100), tape)
        // When it breaks off, the listener does not hear the beginning twice.
        now += 2000
        send(1..70)
        now += 2000
        send(1..100)
        assertEquals((1..100) + (1..100) + (1..100) + (1..100), tape)
    }

    @Test
    fun `remembers enough for a long beginning, and forgets the rest`() {
        live(1..10_000)
        now += 2000
        send(8100..10_100)
        assertEquals((1..10_100).toList(), tape)
        now += 2000
        send(2000..2100)
        assertEquals(10_100 + 101, tape.size)
        assertTrue(tape.last() == 2100)
    }
}
