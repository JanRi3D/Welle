package me.ri3d.welle.net

import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.FrameHeader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FragmentedMp4Test {
    private val frames = ArrayList<ByteArray>()
    private val reader = FragmentedMp4 { frames += it }
    private val raw = List(10) { mark -> ByteArray(200 + mark * 31) { (it + mark).toByte() } }

    private fun read(bytes: ByteArray, step: Int = bytes.size) {
        frames.clear()
        for (at in bytes.indices step step) reader.add(bytes, at, minOf(step, bytes.size - at))
    }

    @Test fun givesEachFrameItsHeader() {
        reader.begin()
        read(Made.moov())
        val fragment = Made.fragment(raw)
        for (step in listOf(1, 7, 100, 1000, fragment.size)) {
            reader.begin()
            read(fragment, step)
            assertEquals(raw.size, frames.size)
            for ((frame, bare) in frames.zip(raw)) {
                val info = FrameHeader.read(frame, 0)!!
                assertEquals(Codec.AAC, info.format.codec)
                assertEquals(44100, info.format.rate)
                assertEquals(2, info.format.channels)
                assertEquals(frame.size, info.size)
                assertArrayEquals(bare, frame.copyOfRange(7, frame.size))
            }
        }
        assertFalse(reader.isForeign)
        assertFalse(reader.isPlus)
    }

    @Test fun readsSeveralFragmentsInOneFile() {
        reader.begin(5000)
        read(Made.join(Made.moov(), Made.fragment(raw.take(3)), Made.box("free", ByteArray(33)), Made.fragment(raw.drop(3))), 555)
        assertEquals(raw.size, frames.size)
        assertArrayEquals(raw[9], frames[9].copyOfRange(7, frames[9].size))
    }

    @Test fun usesTheUsualSize() {
        val equal = List(4) { mark -> ByteArray(300) { mark.toByte() } }
        reader.begin()
        read(Made.join(Made.moov(usualSize = 300), Made.fragment(equal, withSizes = false)))
        assertEquals(listOf(0, 1, 2, 3), frames.map { it.last().toInt() })
    }

    @Test fun readsHowTheSoundIsPacked() {
        fun format(vararg config: Int): FrameHeader.Info? {
            reader.begin()
            read(Made.join(Made.moov(Made.bytes(*config)), Made.fragment(raw)))
            return frames.firstOrNull()?.let { FrameHeader.read(it, 0) }
        }
        assertEquals(48000, format(0x11, 0x90)!!.format.rate) // AAC-LC, 48 kHz, stereo
        assertEquals(1, format(0x12, 0x08)!!.format.channels) // mono
        // AAC+ that says so: 22.05 kHz that become 44.1 kHz
        assertEquals(22050, format(0x2b, 0x92, 0x08)!!.format.rate)
        assertTrue(reader.isPlus)
        assertEquals(null, format(0xf9, 0x50, 0x00)) // xHE-AAC has no place in ADTS
        assertTrue(reader.isForeign)
        assertEquals(null, format(0x12, 0x14)) // 960 samples
    }

    @Test fun knowsForeignSound() {
        reader.begin()
        read(Made.join(Made.moov(kind = "Opus"), Made.fragment(raw)))
        assertTrue(reader.isForeign)
        assertEquals(0, frames.size)
        reader.begin()
        read(Made.join(Made.moov(kind = "enca"), Made.fragment(raw)))
        assertTrue(reader.isForeign)
    }

    @Test fun readsABoxWithoutASize() {
        val fragment = Made.fragment(raw)
        val mdat = String(fragment, Charsets.ISO_8859_1).indexOf("mdat") - 4
        for (i in 0..3) fragment[mdat + i] = 0
        reader.begin()
        read(Made.join(Made.moov(), fragment), 400)
        assertEquals(raw.size, frames.size)
    }

    @Test fun doesNotBelieveInMillionsOfFrames() {
        val run = Made.box("trun", Made.int(0), Made.int(100_000))
        val fragment = Made.box("moof", Made.box("traf", Made.box("tfhd", Made.int(0x10), Made.int(2), Made.int(1)), *Array(400) { run }))
        reader.begin()
        read(Made.moov())
        val before = Runtime.getRuntime().run { System.gc(); totalMemory() - freeMemory() }
        read(fragment)
        val after = Runtime.getRuntime().run { System.gc(); totalMemory() - freeMemory() }
        assertTrue("${(after - before) / 1_000_000} MB", after - before < 20_000_000)
    }

    @Test fun survivesRubbish() {
        val file = Made.join(Made.moov(), Made.fragment(raw))
        val random = java.util.Random(1)
        repeat(2000) {
            val damaged = file.clone()
            repeat(3) { damaged[random.nextInt(1200)] = random.nextInt().toByte() }
            reader.begin()
            read(damaged, 1000)
        }
    }
}
