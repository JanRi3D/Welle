package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingTest {
    @Test
    fun `a text is read however an editor saved it`() {
        val text = "Grüße aus Köln"
        assertEquals(text, textOf(text.toByteArray()))
        assertEquals(text, textOf("\uFEFF$text".toByteArray()))
        assertEquals(text, textOf(text.toByteArray(Charsets.UTF_16)))
        assertEquals(text, textOf("\uFEFF$text".toByteArray(Charsets.UTF_16LE)))
        assertEquals("", textOf(ByteArray(0)))
    }

    @Test
    fun `half a little picture is no letter`() {
        val name = "Radio \uD83C\uDFB5\uD83C\uDFB6"
        assertEquals("Radio ", name.begin(7))
        assertEquals("Radio \uD83C\uDFB5", name.begin(8))
        assertEquals("Radio \uD83C\uDFB5", name.begin(9))
        assertEquals(name, name.begin(10))
        assertEquals(name, name.begin(100))
    }

    @Test
    fun `what was pasted fits in one line`() {
        assertEquals("Radio Eins aus Potsdam", "\n Radio  Eins\r\n\taus Potsdam \n".inOneLine())
        assertEquals("Fritz", "Fritz".inOneLine())
        assertEquals("", " \n ".inOneLine())
    }

    @Test
    fun `damaged JSON is none`() {
        assertEquals(1, parseJson("""{"a": 1}""")!!.getInt("a"))
        assertNull(parseJson("""{"a": """))
        assertNull(parseJson(""))
        assertNull(parseJson("[1]"))
    }
}
