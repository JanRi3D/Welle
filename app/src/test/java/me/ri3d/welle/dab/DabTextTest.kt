package me.ri3d.welle.dab

import org.junit.Assert.assertEquals
import org.junit.Test

class DabTextTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private val latin = 0
    private val ucs2 = 6
    private val utf8 = 15

    @Test
    fun `the alphabet of the EBU has its letters elsewhere`() {
        assertEquals("Süd €5 30°", DabText.read(bytes('S'.code, 0x99, 'd'.code, 0x20, 0xA9, '5'.code, 0x20, '3'.code, '0'.code, 0xBB), latin))
        assertEquals("ÄÖÜäöüß ł\$", DabText.read(bytes(0xD1, 0xD7, 0xD9, 0x91, 0x97, 0x99, 0x8D, 0x20, 0x24, 0xAB), latin))
    }

    @Test
    fun `other alphabets`() {
        assertEquals("Künstler – Lied 🎵", DabText.read("Künstler – Lied 🎵".toByteArray(), utf8))
        assertEquals("Ж€", DabText.read(bytes(0x04, 0x16, 0x20, 0xAC), ucs2))
        assertEquals("Ж", DabText.read(bytes(0x04, 0x16, 0x20), ucs2))
        assertEquals("é", DabText.read(bytes(0xE9), 4))
    }

    @Test
    fun `a letter that is cut off goes`() {
        assertEquals("Mü", DabText.read(bytes(0x4D, 0xC3, 0xBC, 0xC3), utf8))
        assertEquals("AB", DabText.read(bytes(0x41, 0xFF, 0x42), utf8))
    }

    @Test
    fun `breaks become blanks and hyphens for the end of a line go`() {
        val text = "\nOne\nTwo\u000B Th\u001Free\u0000 \n".toByteArray()
        assertEquals("One Two Three", DabText.read(text, utf8))
        assertEquals("One Two Three", DabText.read(text, latin))
        assertEquals("One Two", DabText.clean("  One\r\n\t Two\u0007\u00AD   "))
    }

    @Test
    fun `nothing stays nothing`() {
        assertEquals("", DabText.read(ByteArray(0), latin))
        assertEquals("", DabText.read(bytes(0, 0, 0x20), utf8))
    }
}
