package me.ri3d.welle.logo

import org.junit.Assert.assertEquals
import org.junit.Test

class LogoMakerTest {
    private fun bytes(vararg parts: Any): ByteArray = parts.flatMap { part ->
        when (part) {
            is Int -> listOf((part shr 8).toByte(), part.toByte())
            else -> (part as ByteArray).toList()
        }
    }.toByteArray()

    /** A part of a JPEG that is not the picture itself. */
    private fun part(kind: Int, size: Int) = bytes(0xFF00 or kind, size + 2, ByteArray(size) { 0x55 })

    private fun isInPieces(vararg parts: Any) = BitmapMaker.isInPieces(bytes(0xFFD8, *parts).inputStream())

    @Test
    fun `knows photos that are read from the top to the bottom`() {
        val camera = part(0xE1, 60_000)
        val tables = part(0xC4, 418)
        assertEquals(true, isInPieces(part(0xE0, 14), camera, part(0xDB, 130), part(0xC0, 15)))
        assertEquals("tables may come first", true, isInPieces(tables, part(0xC1, 15)))
        assertEquals("fill bytes", true, isInPieces(byteArrayOf(-1, -1), part(0xC0, 15)))
        assertEquals("in several rounds", false, isInPieces(camera, part(0xC2, 15)))
        assertEquals("no frame", false, isInPieces(tables, part(0xDA, 10)))
        assertEquals("cut off", false, isInPieces(camera.copyOf(1000)))
        assertEquals("damaged", false, isInPieces(ByteArray(100)))
        assertEquals("a PNG", false, BitmapMaker.isInPieces(byteArrayOf(-119, 80, 78, 71).inputStream()))
    }
}
