package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class BlockTest {
    private fun block(rate: Int, frames: Int, vararg samples: Int) = Block().also {
        it.rate = rate
        it.frames = frames
        for (i in samples.indices) it.pcm[i] = samples[i].toShort()
    }

    private fun Block.sound() = pcm.take(2 * frames).map { it.toInt() }

    @Test
    fun `one channel becomes two`() {
        val block = block(48000, 3, 1, -2, 32767)
        block.arrange(1)
        assertEquals(listOf(1, 1, -2, -2, 32767, 32767), block.sound())
    }

    @Test
    fun `two channels stay as they are`() {
        val block = block(48000, 2, 1, 2, 3, 4)
        block.arrange(2)
        assertEquals(listOf(1, 2, 3, 4), block.sound())
    }

    @Test
    fun `more channels are mixed`() {
        // Left, right, middle, bass, left behind, right behind.
        val six = block(48000, 2, 1000, 0, 0, 9999, 0, 0, 0, 0, 2000, 9999, 0, 1000)
        six.arrange(6)
        assertEquals(listOf(500, 0, 707, 1060), six.sound())
        val four = block(48000, 1, 1000, 2000, 1000, 0)
        four.arrange(4)
        assertEquals(listOf(853, 1000), four.sound())
        val three = block(48000, 1, 32767, -32768, 32767)
        three.arrange(3)
        assertEquals(listOf(27966, -4800), three.sound())
    }

    @Test
    fun `a rate that is too high for Android 4 is halved`() {
        val block = Block()
        block.reserve(4096)
        block.rate = 96000
        block.frames = 4096
        for (i in 0 until 4096) {
            block.pcm[2 * i] = (10000 * sin(2 * PI * 1000 * i / 96000)).toInt().toShort()
            block.pcm[2 * i + 1] = 77
        }
        val length = block.lengthUs
        block.arrange(2)
        assertEquals(48000, block.rate)
        assertEquals(length, block.lengthUs)
        for (i in 0 until 2048) {
            assertEquals(10000 * sin(2 * PI * 1000 * (i + 0.25) / 48000), block.pcm[2 * i].toDouble(), 30.0)
            assertEquals(77, block.pcm[2 * i + 1].toInt())
        }
    }

    @Test
    fun `cuts the beginning off`() {
        val block = block(1000, 4, 1, 2, 3, 4, 5, 6, 7, 8)
        block.timeUs = 50
        block.cut(1)
        assertEquals(listOf(3, 4, 5, 6, 7, 8), block.sound())
        assertEquals(1050, block.timeUs)
        assertFalse(block.isEmpty)
        assertTrue(block(1000, 2, 0, 0, 0, 0, 5).isEmpty)
    }
}
