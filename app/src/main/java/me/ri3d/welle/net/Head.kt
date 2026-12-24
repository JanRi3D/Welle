package me.ri3d.welle.net

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** What a server says before the body: in HTTP, or like old Shoutcast servers with "ICY 200 OK". */
internal class Head(val status: Int, val headers: Map<String, String>) {

    /** The body that follows on [input], without what the protocol puts between it. */
    fun body(input: InputStream): InputStream {
        val length = headers["content-length"]?.toLongOrNull()
        return when {
            status == 204 || status == 304 -> MeasuredBody(input, 0)
            headers["transfer-encoding"].orEmpty().contains("chunked", ignoreCase = true) -> ChunkedBody(input)
            length != null && length >= 0 -> MeasuredBody(input, length)
            else -> input
        }
    }

    companion object {
        private const val LIMIT = 65_536

        fun read(input: InputStream): Head {
            while (true) {
                val head = readOne(input)
                // "100 Continue" and its like only announce the real answer.
                if (head.status !in 100..199) return head
            }
        }

        private fun readOne(input: InputStream): Head {
            var left = LIMIT
            fun next(): String = line(input, left).also { left -= it.length + 2 }

            var first = next()
            while (first.isEmpty()) first = next()
            val words = first.split(' ').filter { it.isNotEmpty() }
            val status = words.getOrNull(1)?.toIntOrNull()
            if (status == null || !(first.startsWith("HTTP/") || first.startsWith("ICY"))) {
                throw IOException("This is no web server: " + first.take(40))
            }
            val headers = HashMap<String, String>()
            while (true) {
                val line = next()
                if (line.isEmpty()) return Head(status, headers)
                val name = line.substringBefore(':', "").trim().lowercase()
                if (name.isNotEmpty() && name !in headers) headers[name] = line.substringAfter(':').trim()
            }
        }
    }
}

/** A stream that is always read in pieces. */
internal abstract class Body : InputStream() {
    private val one = ByteArray(1)

    override fun read(): Int = if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    abstract override fun read(into: ByteArray, at: Int, count: Int): Int
}

/** A body whose length the server has told. */
internal class MeasuredBody(private val input: InputStream, private var left: Long) : Body() {
    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (left == 0L) return -1
        val n = input.read(into, at, minOf(count.toLong(), left).toInt())
        if (n < 0) throw EOFException("The answer is not complete")
        left -= n
        return n
    }
}

/** A body in chunks, each with its length in front. */
internal class ChunkedBody(private val input: InputStream) : Body() {
    private var left = 0L
    private var begun = false
    private var over = false

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (left == 0L && !over) next()
        if (over) return -1
        val n = input.read(into, at, minOf(count.toLong(), left).toInt())
        if (n < 0) throw EOFException("The answer is not complete")
        left -= n
        return n
    }

    private fun next() {
        if (begun) line(input, 2) // the line break after a chunk
        begun = true
        left = line(input, 1024).substringBefore(';').trim().toLongOrNull(16)?.takeIf { it >= 0 }
            ?: throw IOException("The answer is damaged")
        over = left == 0L
    }
}

/** A body that the server packed because it was asked to. */
internal class UnpackedBody private constructor(private val packed: InputStream) : Body() {
    private var plain: GZIPInputStream? = null
    private var over = false

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (over) return -1
        // This already waits for the first bytes, so not before somebody wants to read.
        val plain = plain ?: GZIPInputStream(packed).also { plain = it }
        var n = -1
        try {
            n = plain.read(into, at, count)
            over = n < 0
        } finally {
            if (n < 0) plain.close() // It has memory outside the heap.
        }
        return n
    }

    companion object {
        /** The body of a reply, by way of [body] if something has to look at the packed bytes. */
        fun of(reply: Http.Reply, body: InputStream = reply.body): InputStream =
            if (reply.headers["content-encoding"].equals("gzip", ignoreCase = true)) UnpackedBody(body) else body
    }
}

/** Reads up to a line break, which is left out. */
private fun line(input: InputStream, limit: Int): String {
    var bytes = ByteArray(128)
    var count = 0
    while (true) {
        val c = input.read()
        if (c < 0) throw EOFException("The answer ends too early")
        if (c == '\n'.code) break
        if (count > limit) throw IOException("The answer is damaged")
        if (count == bytes.size) bytes = bytes.copyOf(count * 2)
        bytes[count++] = c.toByte()
    }
    if (count > 0 && bytes[count - 1] == '\r'.code.toByte()) count--
    return Titles.decode(bytes, 0, count)
}
