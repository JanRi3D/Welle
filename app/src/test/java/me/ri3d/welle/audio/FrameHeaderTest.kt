package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FrameHeaderTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun check(info: FrameHeader.Info?, codec: Codec, rate: Int, channels: Int, size: Int, kbps: Int) {
        assertNotNull(info)
        assertEquals(Format(codec, rate, channels), info!!.format)
        assertEquals(size, info.size)
        assertEquals(kbps, info.kbps)
    }

    @Test
    fun `MP3 as web stations send it`() {
        // 128 kbps at 44.1 kHz, without and with a padding byte, then 192 kbps at 48 kHz.
        check(FrameHeader.read(bytes(0xff, 0xfb, 0x90, 0x44), 0), Codec.MP3, 44100, 2, 417, 128)
        check(FrameHeader.read(bytes(0xff, 0xfb, 0x92, 0x44), 0), Codec.MP3, 44100, 2, 418, 128)
        check(FrameHeader.read(bytes(0xff, 0xfb, 0xb4, 0x04), 0), Codec.MP3, 48000, 2, 576, 192)
        check(FrameHeader.read(bytes(0xff, 0xfa, 0x98, 0xc0), 0), Codec.MP3, 32000, 1, 576, 128)
    }

    @Test
    fun `MP3 at the low rates has half the samples`() {
        check(FrameHeader.read(bytes(0xff, 0xf3, 0x80, 0xc4), 0), Codec.MP3, 22050, 1, 208, 64)
        check(FrameHeader.read(bytes(0xff, 0xf3, 0x84, 0x04), 0), Codec.MP3, 24000, 2, 192, 64)
        check(FrameHeader.read(bytes(0xff, 0xe3, 0x18, 0xc4), 0), Codec.MP3, 8000, 1, 72, 8)
    }

    @Test
    fun `Layer II as DAB sends it`() {
        check(FrameHeader.read(bytes(0xff, 0xfd, 0xa4, 0x04), 0), Codec.MP2, 48000, 2, 576, 192)
        check(FrameHeader.read(bytes(0xff, 0xfc, 0x44, 0xc0), 0), Codec.MP2, 48000, 1, 192, 64)
        // DAB at 24 kHz: 1152 samples too, so the frame is as long as at the high rate.
        check(FrameHeader.read(bytes(0xff, 0xf5, 0x84, 0xc4), 0), Codec.MP2, 24000, 1, 384, 64)
        check(FrameHeader.read(bytes(0xff, 0xfd, 0xe0, 0x04), 0), Codec.MP2, 44100, 2, 1253, 384)
    }

    @Test
    fun `AAC with ADTS`() {
        // Profile LC, 44.1 kHz, stereo, 371 bytes, no checksum.
        check(FrameHeader.read(bytes(0xff, 0xf1, 0x50, 0x80, 0x2e, 0x7f, 0xfc), 0), Codec.AAC, 44100, 2, 371, 128)
        // MPEG-2, 22.05 kHz, mono, with checksum.
        check(FrameHeader.read(bytes(0xff, 0xf8, 0x5c, 0x40, 0x2e, 0x7f, 0xfc), 0), Codec.AAC, 22050, 1, 371, 64)
        check(FrameHeader.read(bytes(0xff, 0xf1, 0x4d, 0xc0, 0x40, 0x1f, 0xfc), 0), Codec.AAC, 48000, 8, 512, 192)
        check(FrameHeader.read(bytes(0xff, 0xf1, 0x50, 0x00, 0x2e, 0x7f, 0xfc), 0), Codec.AAC, 44100, 2, 371, 128)
    }

    @Test
    fun `reads at any place and stops at the end`() {
        val data = bytes(1, 2, 0xff, 0xfb, 0x90, 0x44)
        assertNull(FrameHeader.read(data, 0))
        check(FrameHeader.read(data, 2), Codec.MP3, 44100, 2, 417, 128)
        assertNull(FrameHeader.read(data, 3))
        assertNull(FrameHeader.read(data, 6))
        assertNull(FrameHeader.read(data, -1))
        assertNull(FrameHeader.read(bytes(0xff, 0xf1, 0x50, 0x80, 0x2e, 0x7f), 0))
    }

    @Test
    fun `refuses what is no header`() {
        assertNull("reserved version", FrameHeader.read(bytes(0xff, 0xeb, 0x90, 0x44), 0))
        assertNull("Layer I", FrameHeader.read(bytes(0xff, 0xff, 0x90, 0x44), 0))
        assertNull("free format", FrameHeader.read(bytes(0xff, 0xfb, 0x00, 0x44), 0))
        assertNull("bad bit rate", FrameHeader.read(bytes(0xff, 0xfb, 0xf0, 0x44), 0))
        assertNull("bad rate", FrameHeader.read(bytes(0xff, 0xfb, 0x9c, 0x44), 0))
        assertNull("Layer II at MPEG-2.5", FrameHeader.read(bytes(0xff, 0xe5, 0x80, 0x44), 0))
        assertNull("ADTS rate 13", FrameHeader.read(bytes(0xff, 0xf1, 0x74, 0x80, 0x2e, 0x7f, 0xfc), 0))
        assertNull("ADTS shorter than its header", FrameHeader.read(bytes(0xff, 0xf1, 0x50, 0x80, 0x00, 0xff, 0xfc), 0))
        assertNull("ADTS with several blocks", FrameHeader.read(bytes(0xff, 0xf1, 0x50, 0x80, 0x2e, 0x7f, 0xfd), 0))
    }

    @Test
    fun `finds every frame of a stream`() {
        val sizes = intArrayOf(417, 418, 418, 417)
        val stream = ByteArray(sizes.sum())
        var at = 0
        for (size in sizes) {
            bytes(0xff, 0xfb, if (size == 418) 0x92 else 0x90, 0x44).copyInto(stream, at)
            at += size
        }
        at = 0
        for (size in sizes) {
            val info = FrameHeader.read(stream, at)!!
            assertEquals(size, info.size)
            at += info.size
        }
        assertEquals(stream.size, at)
    }
}
