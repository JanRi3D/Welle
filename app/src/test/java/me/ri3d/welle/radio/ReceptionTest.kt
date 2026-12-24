package me.ri3d.welle.radio

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceptionTest {
    private val loop = FakeLoop()
    private val reception = Reception(loop)

    /** [count] frames of 20 ms at once, and then as long as they last. */
    private fun frames(count: Int, lost: Int = 0) {
        repeat(count - lost) { reception.frame(ByteArray(1)) }
        loop.pass(count * 20L)
    }

    init {
        reception.format(Format(Codec.AAC_960, 48000, 2))
    }

    @Test
    fun `it counts how long the sound has been coming`() {
        assertEquals(0, reception.steadyMs)
        repeat(50) { frames(10) }
        assertEquals(10_000, reception.steadyMs)
    }

    @Test
    fun `a gap starts the count anew`() {
        repeat(20) { frames(10) }
        assertEquals(4_000, reception.steadyMs)
        loop.pass(400)
        assertEquals(4_400, reception.steadyMs)
        loop.pass(200)
        assertEquals(0, reception.steadyMs)
        repeat(5) { frames(10) }
        assertEquals(1_000, reception.steadyMs)
    }

    @Test
    fun `sound with many holes is not steady`() {
        repeat(100) { frames(10, lost = 2) }
        assertTrue(reception.steadyMs < 3_000)
    }

    @Test
    fun `it counts for how long nothing has come`() {
        loop.pass(7_000)
        assertEquals(7_000, reception.silentMs)
        reception.frame(ByteArray(1))
        assertEquals(0, reception.silentMs)
        loop.pass(3_000)
        assertEquals(3_000, reception.silentMs)
    }

    @Test
    fun `the player gets all that comes`() {
        val got = ArrayList<Any>()
        val reception = Reception(loop, object : Sink {
            override fun format(format: Format) {
                got += format
            }

            override fun frame(data: ByteArray) {
                got += data
            }

            override fun text(text: RadioText) {
                got += text
            }

            override fun slide(slide: Slide) {
                got += slide
            }
        })
        val all = listOf(Format(Codec.AAC_960, 48000, 2), ByteArray(3), RadioText("Hello"), Slide(ByteArray(1), 5))
        reception.format(all[0] as Format)
        reception.frame(all[1] as ByteArray)
        reception.text(all[2] as RadioText)
        reception.slide(all[3] as Slide)
        assertEquals(all, got)
        assertEquals(0, reception.silentMs)
    }

    @Test
    fun `without a format there is no sound`() {
        val reception = Reception(loop)
        repeat(100) {
            reception.frame(ByteArray(1))
            loop.pass(20)
        }
        assertTrue(reception.steadyMs < 1_000)
    }
}
