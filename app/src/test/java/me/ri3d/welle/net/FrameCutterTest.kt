package me.ri3d.welle.net

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.FrameHeader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameCutterTest {
    private val frames = ArrayList<ByteArray>()
    private val infos = ArrayList<FrameHeader.Info>()
    private val tags = ArrayList<ByteArray>()
    private val cutter = FrameCutter({ tags += it }) { info, data ->
        infos += info
        frames += data
    }

    private fun assertFrames(vararg wanted: ByteArray) {
        assertEquals(wanted.size, frames.size)
        wanted.forEachIndexed { i, frame -> assertArrayEquals("$i", frame, frames[i]) }
    }

    @Test fun cutsWhereverTheNetworkDid() {
        for (make in listOf(Made::mp3, Made::mp2, { mark: Int -> Made.aac(mark, 300 + mark * 13) })) {
            val wanted = List(20) { make(it) }
            val stream = Made.join(wanted)
            for (step in listOf(1, 3, 188, 1000, stream.size)) {
                frames.clear()
                for (at in stream.indices step step) cutter.add(stream, at, minOf(step, stream.size - at))
                assertFrames(*wanted.dropLast(1).toTypedArray()) // the last one waits for the next
                cutter.flush()
                assertFrames(*wanted.toTypedArray())
                cutter.reset()
            }
        }
        assertEquals(setOf(Codec.MP3, Codec.MP2, Codec.AAC), infos.map { it.format.codec }.toSet())
    }

    @Test fun findsTheBeginning() {
        // The end of a frame, with bytes in it that look like a header.
        val before = Made.join(ByteArray(100) { 5 }, Made.mp3(1).copyOf(4), ByteArray(200) { 9 }, Made.bytes(0xff, 0xff, 0xfb))
        cutter.add(Made.join(before, Made.mp3(1), Made.mp3(2), Made.mp3(3)))
        assertFrames(Made.mp3(1), Made.mp3(2))
    }

    @Test fun findsBackAfterDamage() {
        cutter.add(Made.join(Made.mp3(1), Made.mp3(2), Made.mp3(3).copyOf(200), Made.mp3(4), Made.mp3(5), ByteArray(50), Made.mp3(6), Made.mp3(7)))
        cutter.flush()
        assertFrames(Made.mp3(1), Made.mp3(2), Made.mp3(4), Made.mp3(6), Made.mp3(7))
    }

    @Test fun followsAChangeOfFormat() {
        cutter.add(Made.join(Made.aac(1), Made.aac(2), Made.aac(3), Made.aac(4, rate = 3), Made.aac(5, rate = 3), Made.aac(6, rate = 3)))
        assertEquals(listOf(44100, 44100, 48000, 48000), infos.map { it.format.rate })
    }

    @Test fun handsOutTags() {
        val tag = Made.tag("TIT2" to Made.utf8("Title"))
        val large = Made.tag("APIC" to ByteArray(200_000) { -1 })
        val stream = Made.join(tag, Made.mp3(1), Made.mp3(2), tag, large, Made.mp3(3), Made.mp3(4), tag)
        for (at in stream.indices step 700) cutter.add(stream, at, minOf(700, stream.size - at))
        cutter.flush()
        assertFrames(Made.mp3(1), Made.mp3(2), Made.mp3(3), Made.mp3(4))
        assertEquals(listOf(tag.size, tag.size, 65_536, tag.size), tags.map { it.size })
        assertArrayEquals(tag, tags[0])
        assertEquals(0, cutter.rubbish)
    }

    @Test fun knowsThatATagHasAnEnd() {
        // It says that it has 256 MB.
        cutter.add(Made.join("ID3".toByteArray(), Made.bytes(4, 0, 0, 0x7f, 0x7f, 0x7f, 0x7f), ByteArray(70_000)))
        assertTrue(cutter.rubbish > 65_536)
        assertTrue(tags.isEmpty())
    }

    @Test fun countsRubbish() {
        cutter.add(ByteArray(100_000) { (it % 251).toByte() })
        assertTrue(cutter.rubbish > 90_000)
        assertFrames()
        cutter.add(Made.join(Made.mp3(1), Made.mp3(2)))
        assertEquals(0, cutter.rubbish)
    }
}
