package me.ri3d.welle.dab

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class ProgrammeTest {
    private val programme = Programme()
    private val sink = FakeSink()

    @Test
    fun `the format comes before the first frame and when it changes`() {
        programme.playTo(sink)
        programme.frame(byteArrayOf(1))
        programme.format(63, 2, 48000, false, false)
        programme.format(63, 2, 48000, false, false)
        programme.frame(byteArrayOf(2))
        programme.format(0, 2, 24000, false, false)
        programme.frame(byteArrayOf(3))
        programme.format(5, 2, 24000, false, false)
        assertEquals(listOf("AAC_960 48000", "frame 2", "MP2 24000", "frame 3"), sink.log)
        assertEquals(2, programme.frames)
    }

    @Test
    fun `text and slides come once however often the station repeats them`() {
        programme.playTo(sink)
        for (i in 1..3) {
            programme.text(RadioText("A"))
            programme.slide(Slide(ByteArray(0), 7))
        }
        programme.text(RadioText("A", "Title"))
        programme.slide(Slide(ByteArray(0), 8))
        assertEquals(listOf("text A", "slide 7", "text A", "slide 8"), sink.log)
    }

    @Test
    fun `a sink that comes later first gets what it has missed`() {
        programme.playTo(FakeSink())
        programme.format(63, 2, 48000, false, false)
        programme.text(RadioText("A"))
        programme.slide(Slide(ByteArray(0), 7))
        programme.playTo(sink)
        assertTrue(sink.log.isEmpty())
        programme.frame(byteArrayOf(1))
        programme.frame(byteArrayOf(2))
        assertEquals(listOf("AAC_960 48000", "text A", "slide 7", "frame 1", "frame 2"), sink.log)
    }

    @Test
    fun `a sink that fails does no harm`() {
        val broken = object : Sink by sink {
            override fun frame(data: ByteArray) = error("full")
        }
        programme.playTo(broken)
        programme.format(63, 2, 48000, false, false)
        programme.frame(byteArrayOf(1))
        programme.text(RadioText("A"))
        assertEquals(listOf("AAC_960 48000", "text A"), sink.log)
    }

    @Test
    fun `the old sink gets nothing more once the change has returned`() {
        repeat(50) {
            val programme = Programme()
            programme.format(63, 2, 48000, false, false)
            val isOver = AtomicBoolean()
            var late = 0
            val watcher = object : Sink by sink {
                override fun format(format: Format) = Unit
                override fun frame(data: ByteArray) {
                    if (isOver.get()) late++
                }
            }
            programme.playTo(watcher)
            val library = Thread { repeat(2000) { programme.frame(ByteArray(0)) } }
            library.start()
            Thread.yield()
            programme.playTo(null)
            isOver.set(true)
            library.join()
            assertEquals(0, late)
        }
    }
}
