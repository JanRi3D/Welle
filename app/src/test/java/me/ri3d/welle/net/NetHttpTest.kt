package me.ri3d.welle.net

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/** Talks to a server inside the test. */
class NetHttpTest {
    private val http = NetHttp(Tls { throw IOException("No certificates here") })
    private val door = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    private val questions = CopyOnWriteArrayList<List<String>>()
    private val visitors = CopyOnWriteArrayList<Socket>()

    /** What the server does with a visitor after it heard the question. */
    @Volatile private var answer: (path: String, visitor: Socket) -> Unit = { _, _ -> }
    private val base = "http://127.0.0.1:${door.localPort}"

    init {
        thread(isDaemon = true) {
            while (true) {
                val visitor = try { door.accept() } catch (e: IOException) { break }
                visitors += visitor
                thread(isDaemon = true) {
                    val lines = generateSequence { visitor.getInputStream().line() }.takeWhile { it.isNotEmpty() }.toList()
                    questions += lines
                    try { answer(lines.first().split(' ')[1], visitor) } catch (e: IOException) { }
                }
            }
        }
    }

    @After fun shut() {
        door.close()
        visitors.forEach { it.close() }
    }

    private fun java.io.InputStream.line(): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val c = read()
            if (c < 0) return null
            if (c == 10) return out.toString().trimEnd('\r')
            out.write(c)
        }
    }

    private fun Socket.say(text: String) = getOutputStream().write(text.toByteArray())
    private fun Http.Reply.text() = use { String(it.body.readBytes()) }

    @Test fun asksAndGetsAnAnswer() {
        answer = { _, visitor ->
            visitor.say("ICY 200 OK\r\ncontent-type:audio/mpeg; x\r\n\r\nsound")
            visitor.close()
        }
        val reply = http.get("$base/live?a=1", mapOf("Icy-MetaData" to "1"))
        assertEquals(200, reply.status)
        assertEquals("audio/mpeg", reply.type)
        assertEquals("$base/live?a=1", reply.address)
        assertEquals("sound", reply.text())
        assertEquals(
            listOf("GET /live?a=1 HTTP/1.1", "Host: 127.0.0.1:${door.localPort}", "User-Agent: Welle/2.0", "Accept: */*", "Icy-MetaData: 1", "Accept-Encoding: gzip", "Connection: close"),
            questions.single(),
        )
    }

    @Test fun anyStatusIsAnAnswer() {
        answer = { _, visitor -> visitor.say("HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\n\r\nno") }
        http.get(base).run {
            assertEquals(404, status)
            assertEquals("no", text())
        }
    }

    @Test fun followsDetours() {
        answer = { path, visitor ->
            visitor.say(
                when (path) {
                    "/a/start" -> "HTTP/1.1 302 Found\r\nLocation: ../b/next?x=1\r\nContent-Length: 0\r\n\r\n"
                    "/b/next?x=1" -> "HTTP/1.1 307 Moved\r\nLocation: $base/c\r\n\r\n"
                    "/c" -> "HTTP/1.1 301 Moved\r\nlocation: //127.0.0.1:${door.localPort}/d\r\n\r\n"
                    "/d" -> "HTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\nhere"
                    "/file" -> "HTTP/1.1 302 Found\r\nLocation: file:///etc/hosts\r\n\r\n"
                    "/nowhere" -> "HTTP/1.1 302 Found\r\nContent-Length: 0\r\n\r\n"
                    else -> "HTTP/1.1 302 Found\r\nLocation: /round\r\n\r\n"
                },
            )
        }
        val reply = http.get("$base/a/start")
        assertEquals("$base/d", reply.address)
        assertEquals("here", reply.text())
        assertEquals(302, http.get("$base/nowhere").also { it.close() }.status)
        assertThrows(IOException::class.java) { http.get("$base/file") }
        questions.clear()
        assertThrows(IOException::class.java) { http.get("$base/round") }
        assertEquals(9, questions.size)
    }

    @Test fun loadsPackedLists() {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write("[1, 2, 3]".toByteArray()) } }.toByteArray()
        answer = { _, visitor ->
            visitor.say("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\nContent-Length: ${packed.size}\r\n\r\n")
            visitor.getOutputStream().write(packed)
        }
        assertEquals("[1, 2, 3]", http.get(base).text())
        assertTrue("Accept-Encoding: gzip" in questions.single())
        http.get(base, mapOf("Accept-Encoding" to "gzip, br")).use { assertArrayEquals(packed, it.body.readBytes()) }
        assertEquals("Accept-Encoding: gzip, br", questions.last().single { it.startsWith("Accept-Encoding") })
    }

    @Test fun givesUpOnAServerThatIsSilent() {
        assertThrows(SocketTimeoutException::class.java) { http.get(base, timeoutMs = 150) }
        answer = { _, visitor -> visitor.say("HTTP/1.1 200 OK\r\n\r\nx") }
        http.get(base, timeoutMs = 150).use { reply ->
            assertEquals('x'.code, reply.body.read())
            assertThrows(SocketTimeoutException::class.java) { reply.body.read() }
        }
        assertHungUp()
    }

    @Test fun anInterruptedCallerLeavesAtOnce() {
        val left = CountDownLatch(1)
        val caller = thread {
            try {
                http.get(base).close()
            } catch (e: InterruptedIOException) {
                if (Thread.currentThread().isInterrupted) left.countDown()
            }
        }
        waitFor { questions.size == 1 }
        caller.interrupt()
        assertTrue(left.await(2, TimeUnit.SECONDS))
        assertHungUp()
    }

    @Test fun closingEndsAReadThatHangs() {
        answer = { _, visitor -> visitor.say("HTTP/1.1 200 OK\r\n\r\nx") }
        val reply = http.get(base)
        val ended = CountDownLatch(1)
        thread {
            try { while (reply.body.read() >= 0) Unit } catch (e: IOException) { }
            ended.countDown()
        }
        Thread.sleep(50)
        assertEquals(1, ended.count)
        reply.close()
        reply.close()
        assertTrue(ended.await(2, TimeUnit.SECONDS))
        assertHungUp()
    }

    @Test fun refusesWhatIsNoAddress() {
        for (url in listOf("", "stream", "rtsp://host/a")) assertThrows(IOException::class.java) { http.get(url) }
        assertThrows(IOException::class.java) { http.get("http://127.0.0.1:${closedPort()}/") }
    }

    private fun closedPort() = ServerSocket(0).run { localPort.also { close() } }

    /** The server sees that nobody is there any more. */
    private fun assertHungUp() = waitFor {
        visitors.all { visitor ->
            visitor.soTimeout = 1
            try { visitor.getInputStream().read() < 0 } catch (e: SocketTimeoutException) { false } catch (e: IOException) { true }
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        repeat(400) {
            if (condition()) return
            Thread.sleep(5)
        }
        fail("Waited in vain")
    }
}
