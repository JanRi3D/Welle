package me.ri3d.welle.net

import me.ri3d.welle.audio.RadioText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Id3Test {
    private val song = RadioText("Björk - Jóga", "Jóga", "Björk")

    @Test fun readsTheSong() {
        val picture = "APIC" to ByteArray(300) { -1 }
        for (version in listOf(3, 4)) {
            val tag = Made.tag("PRIV" to ByteArray(200), "TPE1" to Made.utf8("Björk"), picture, "TIT2" to Made.utf8("Jóga\u0000"), version = version)
            assertEquals(tag.size, Id3.size(tag, 0))
            assertEquals(song, Id3.song(tag))
        }
    }

    @Test fun readsAllAlphabets() {
        val utf16 = Made.join(Made.bytes(1), "Björk\u0000".toByteArray(Charsets.UTF_16))
        val big = Made.join(Made.bytes(2), "Jóga".toByteArray(Charsets.UTF_16BE))
        assertEquals(song, Id3.song(Made.tag("TPE1" to utf16, "TIT2" to big)))
        val latin = Made.join(Made.bytes(0), "Björk - Jóga".toByteArray(Charsets.ISO_8859_1))
        assertEquals(song, Id3.song(Made.tag("TIT2" to latin)))
        assertEquals(song, Id3.song(Made.tag("TIT2" to Made.utf8("Jóga\u0000Other"), "TPE1" to Made.utf8("\u0000Björk\u0000Guest"))))
    }

    @Test fun readsTheOldestVersion() {
        fun field(name: String, text: String) = Made.join(name.toByteArray(), Made.bytes(0, 0, text.length + 1, 0), text.toByteArray())
        val inside = Made.join(field("TT2", "Title"), field("TP1", "Artist"))
        val tag = Made.join("ID3".toByteArray(), Made.bytes(2, 0, 0), Made.sevens(inside.size), inside)
        assertEquals(RadioText("Artist - Title", "Title", "Artist"), Id3.song(tag))
    }

    @Test fun skipsAnExtendedHeader() {
        val title = "TIT2" to Made.utf8("News")
        assertEquals(RadioText("News"), Id3.song(Made.tag(title, version = 4, flags = 0x40, before = Made.bytes(0, 0, 0, 6, 1, 0))))
        assertEquals(RadioText("News"), Id3.song(Made.tag(title, version = 3, flags = 0x40, before = Made.bytes(0, 0, 0, 6, 0, 0, 0, 0, 0, 0))))
    }

    @Test fun survivesDamage() {
        assertNull(Id3.song(Made.tag()))
        assertNull(Id3.song(Made.tag("PRIV" to ByteArray(50))))
        val tag = Made.tag("TIT2" to Made.utf8("Title"))
        tag[14] = 0x7f // a size far beyond the end
        assertNull(Id3.song(tag))
        for (size in 10..tag.size) Id3.song(tag.copyOf(size))
        assertEquals(0, Id3.size("ID3\u0004\u0000\u0000".toByteArray() + Made.bytes(0x80, 0, 0, 0), 0))
        assertEquals(0, Id3.size(ByteArray(10), 0))
        assertEquals(10 + 129 + 10, Id3.size("ID3".toByteArray() + Made.bytes(4, 0, 0x10, 0, 0, 1, 1), 0))
    }
}
