package me.ri3d.welle.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPOutputStream

class HeadTest {
    /** Gives one byte at a time, as a slow connection may. */
    private class Slow(private val from: InputStream) : InputStream() {
        override fun read() = from.read()
        override fun read(into: ByteArray, at: Int, count: Int) = from.read(into, at, minOf(count, 1))
    }

    private fun answer(text: String) = Slow(ByteArrayInputStream(text.toByteArray(Charsets.ISO_8859_1)))
    private fun body(text: String) = answer(text).let { Head.read(it).body(it).readBytes().toString(Charsets.ISO_8859_1) }

    @Test fun readsHttp() {
        val head = Head.read(answer("HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\nX: a:b\r\nx: second\r\nno colon\r\n\r\nrest"))
        assertEquals(200, head.status)
        assertEquals(mapOf("content-type" to "audio/mpeg", "x" to "a:b"), head.headers)
    }

    @Test fun readsShoutcast() {
        val head = Head.read(answer("ICY 200 OK\r\nicy-notice1:<BR>Winamp\r\nicy-br:128\r\nicy-metaint:8192\nicy-name:Caf\u00e9\n\n"))
        assertEquals(200, head.status)
        assertEquals("128", head.headers["icy-br"])
        assertEquals("8192", head.headers["icy-metaint"])
        assertEquals("Café", head.headers["icy-name"])
        assertEquals(400, Head.read(answer("ICY 400 Server Full\r\n\r\n")).status)
    }

    @Test fun waitsForTheRealAnswer() =
        assertEquals("ok", body("\r\nHTTP/1.1 100 Continue\r\n\r\nHTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok and more"))

    @Test fun refusesOtherServers() {
        assertThrows(IOException::class.java) { Head.read(answer("invalid password\r\n\r\n")) }
        assertThrows(IOException::class.java) { Head.read(answer("HTTP/1.1\r\n\r\n")) }
        assertThrows(EOFException::class.java) { Head.read(answer("HTTP/1.1 200 OK\r\nA: b\r\n")) }
        assertThrows(IOException::class.java) { Head.read(answer("HTTP/1.1 200 OK\r\nA: " + "b".repeat(70_000) + "\r\n\r\n")) }
        assertThrows(IOException::class.java) { Head.read(answer("HTTP/1.1 200 OK\r\n" + "A: b\r\n".repeat(20_000) + "\r\n")) }
    }

    @Test fun readsChunks() {
        assertEquals("Hello world", body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nHello\r\n006;x=y\r\n world\r\n0\r\nT: x\r\n\r\n"))
        assertEquals("", body("HTTP/1.1 200 OK\r\nTransfer-Encoding: Chunked\r\n\r\n0\r\n\r\n"))
    }

    @Test fun noticesWhatIsMissing() {
        assertThrows(EOFException::class.java) { body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nHel") }
        assertThrows(EOFException::class.java) { body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nHello\r\n") }
        assertThrows(IOException::class.java) { body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nxyz\r\n") }
        assertThrows(IOException::class.java) { body("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n2\r\nHello\r\n") }
        assertThrows(EOFException::class.java) { body("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nHel") }
    }

    @Test fun readsToTheEndWithoutALength() {
        assertEquals("Hello", body("HTTP/1.0 200 OK\r\n\r\nHello"))
        assertEquals("", body("HTTP/1.0 204 No Content\r\n\r\nHello"))
    }

    @Test fun unpacks() {
        val text = "station ".repeat(1000).toByteArray()
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text) } }.toByteArray()
        fun reply(headers: Map<String, String>, body: ByteArray) = Http.Reply(200, headers, Slow(ByteArrayInputStream(body)), "") {}
        assertArrayEquals(text, UnpackedBody.of(reply(mapOf("content-encoding" to "GZIP"), packed)).readBytes())
        assertArrayEquals(packed, UnpackedBody.of(reply(emptyMap(), packed)).readBytes())
    }
}
