package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class AacConfigTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString(" ") { "%02x".format(it) }

    private fun dab(rate: Int, channels: Int, sbr: Boolean, ps: Boolean, explicit: Boolean = true) =
        hex(AacConfig.dab(Format(Codec.AAC_960, rate, channels, sbr, ps), explicit))

    @Test
    fun `DAB+ names its extensions`() {
        // 00101 0110 0010 0011 00010 100: SBR, core 24 kHz stereo, 48 kHz, LC, 960
        assertEquals("2b 11 8a 00", dab(48000, 2, sbr = true, ps = false))
        // 11101 0110 0001 0011 00010 100: PS, core 24 kHz mono, 48 kHz, LC, 960
        assertEquals("eb 09 8a 00", dab(48000, 2, sbr = true, ps = true))
        // 00101 1000 0010 0101 00010 100: core 16 kHz, 32 kHz
        assertEquals("2c 12 8a 00", dab(32000, 2, sbr = true, ps = false))
        assertEquals("ec 0a 8a 00", dab(32000, 2, sbr = true, ps = true))
        // Mono without PS stays mono.
        assertEquals("2b 09 8a 00", dab(48000, 1, sbr = true, ps = false))
    }

    @Test
    fun `DAB+ without extensions`() {
        // 00010 0011 0010 100
        assertEquals("11 94", dab(48000, 2, sbr = false, ps = false))
        assertEquals("12 94", dab(32000, 2, sbr = false, ps = false))
        assertEquals("11 8c", dab(48000, 1, sbr = false, ps = false))
    }

    @Test
    fun `the second try describes only the core`() {
        // 00010 0110 0010 100
        assertEquals("13 14", dab(48000, 2, sbr = true, ps = false, explicit = false))
        assertEquals("13 0c", dab(48000, 2, sbr = true, ps = true, explicit = false))
        assertEquals("14 14", dab(32000, 2, sbr = true, ps = false, explicit = false))
    }

    @Test
    fun `ADTS says the same`() {
        val frame = byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0x50, 0x80.toByte(), 0x2e, 0x7f, 0xfc.toByte())
        val format = FrameHeader.read(frame, 0)!!.format
        // 00010 0100 0010 000: LC, 44.1 kHz, stereo, 1024
        assertEquals("12 10", hex(AacConfig.adts(frame, format)))
    }
}
