package me.ri3d.welle.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class IcyBodyTest {
    private fun block(text: String): ByteArray {
        val bytes = text.toByteArray()
        val size = (bytes.size + 15) / 16
        return Made.join(Made.bytes(size), bytes.copyOf(size * 16))
    }

    @Test fun takesTheTextsOut() {
        val sound = ByteArray(1000) { it.toByte() }
        val stream = Made.join(
            sound.copyOfRange(0, 300), block("StreamTitle='A - B';"),
            sound.copyOfRange(300, 600), block(""),
            sound.copyOfRange(600, 900), block("StreamTitle='" + "x".repeat(4000) + "';"),
            sound.copyOfRange(900, 1000),
        )
        for (most in listOf(1, 2, 7, 299, 300, 301, 8192)) {
            val texts = ArrayList<String>()
            val body = IcyBody(Made.Drops(stream, most), 300) { texts += it.trimEnd('\u0000') }
            assertArrayEquals("$most", sound, body.readBytes())
            assertEquals("$most", listOf("StreamTitle='A - B';", "StreamTitle='" + "x".repeat(4000) + "';"), texts)
        }
    }

    @Test fun endsInTheMiddleOfAText() {
        val stream = Made.join(ByteArray(10), block("StreamTitle='A - B';").copyOf(9))
        assertEquals(10, IcyBody(Made.Drops(stream, 100), 10) { throw AssertionError(it) }.readBytes().size)
        assertEquals(10, IcyBody(Made.Drops(ByteArray(10), 100), 10) { throw AssertionError(it) }.readBytes().size)
    }
}
