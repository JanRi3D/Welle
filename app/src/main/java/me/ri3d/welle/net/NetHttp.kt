package me.ri3d.welle.net

import android.content.Context
import android.util.Base64
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Speaks HTTP over sockets of its own, because Android's client neither understands old Shoutcast servers nor,
 * on Android 4, gets through to the servers of today. There is one for the whole app.
 *
 * The time a caller allows is for one server to begin its answer, and then for each pause in the body. A
 * thread that is interrupted leaves [get] at once. Answers may come packed and are unpacked here; whoever
 * sets "Accept-Encoding" gets the body as it was sent.
 */
class NetHttp internal constructor(private val tls: Tls) : Http {
    constructor(context: Context) : this(Tls { context.assets.open("cacerts.pem") })

    /** Does what cannot be interrupted, so that the callers can. */
    private val crew = ThreadPoolExecutor(0, Int.MAX_VALUE, 5, TimeUnit.SECONDS, SynchronousQueue()) { work ->
        Thread(work, "Welle web").apply { isDaemon = true }
    }

    /** Without a network the system can take half a minute to look up a name, and nothing stops it. */
    private val lookups = Semaphore(6)

    override fun get(url: String, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
        var address = Address.of(url) ?: throw IOException("No web address")
        val packed = PACKING !in headers
        val all = if (packed) headers + (PACKING to "gzip") else headers
        repeat(DETOURS + 1) {
            val reply = ask(address, all, timeoutMs)
            val link = reply.headers["location"]
            if (reply.status !in MOVED || link == null) return if (packed) unpacked(reply) else reply
            reply.close()
            address = address.resolve(link) ?: throw IOException("${address.host} leads out of the web")
        }
        throw IOException("Too many detours from ${Address.hostOf(url)}")
    }

    private fun unpacked(reply: Http.Reply): Http.Reply {
        val body = UnpackedBody.of(reply)
        if (body === reply.body) return reply
        return Http.Reply(reply.status, reply.headers - setOf("content-encoding", "content-length"), body, reply.address, reply)
    }

    private fun ask(address: Address, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
        if (address.secure) tls.prepare()
        val line = Line()
        val reply = FutureTask { line.ask(address, headers, timeoutMs) }
        val problem = try {
            crew.execute(reply)
            return reply.get(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
        } catch (e: ExecutionException) {
            // Closed sockets make old Androids throw all sorts of things.
            e.cause as? IOException ?: IOException(e.cause)
        } catch (e: TimeoutException) {
            SocketTimeoutException("No answer from ${address.host}")
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            InterruptedIOException("Called off")
        }
        line.close()
        reply.cancel(true)
        throw problem
    }

    private fun lookUp(host: String): List<InetAddress> {
        lookups.acquire()
        try {
            // Many phones offer IPv6 to the car without carrying it any further.
            return InetAddress.getAllByName(host).sortedBy { it is Inet6Address }.take(4)
        } finally {
            lookups.release()
        }
    }

    private fun request(address: Address, headers: Map<String, String>): ByteArray {
        val lines = arrayListOf("GET ${address.path} HTTP/1.1", "Host: ${address.server}", "User-Agent: Welle/2.0", "Accept: */*")
        if (address.login.isNotEmpty()) lines += "Authorization: Basic " + Base64.encodeToString(address.credentials.toByteArray(), Base64.NO_WRAP)
        for ((name, value) in headers) lines += "$name: $value"
        lines += "Connection: close"
        return (lines.joinToString("\r\n") + "\r\n\r\n").toByteArray()
    }

    /** One connection. Any thread can close it at any time, even while it is being made. */
    private inner class Line : Closeable {
        private var plain: Socket? = null
        private var secure: Socket? = null
        private var closed = false

        fun ask(address: Address, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
            var socket = connect(lookUp(address.host), address.port, timeoutMs)
            if (address.secure) {
                val around = tls.around(socket, address.host, address.port)
                keep { secure = around }
                around.soTimeout = timeoutMs
                tls.greet(around, address.host)
                socket = around
            }
            socket.getOutputStream().run {
                write(request(address, headers))
                flush()
            }
            val input = BufferedInputStream(Guarded(socket.getInputStream()), 8192)
            val head = Head.read(input)
            return Http.Reply(head.status, head.headers, head.body(input), address.toString(), this)
        }

        private fun connect(hosts: List<InetAddress>, port: Int, timeoutMs: Int): Socket {
            var problem = IOException("No such host")
            for ((i, host) in hosts.withIndex()) {
                val socket = Socket()
                keep { plain = socket }
                try {
                    socket.connect(InetSocketAddress(host, port), (timeoutMs / (hosts.size - i)).coerceAtLeast(2000))
                    socket.tcpNoDelay = true
                    socket.soTimeout = timeoutMs
                    return socket
                } catch (e: IOException) {
                    shut(socket)
                    problem = e
                }
            }
            throw problem
        }

        private inline fun keep(change: () -> Unit) = synchronized(this) {
            if (closed) throw SocketException("Closed")
            change()
        }

        override fun close() {
            val sockets = synchronized(this) {
                if (closed) return
                closed = true
                listOf(secure, plain)
            }
            // Wakes up whoever reads. It sends nothing, so even the main thread may do it.
            try {
                plain?.shutdownInput()
            } catch (e: Exception) {
                // It is not connected yet, or already gone.
            }
            // An encrypted connection says goodbye to the server when it is closed.
            crew.execute { sockets.forEach(::shut) }
        }

        private fun shut(socket: Socket?) {
            try {
                socket?.close()
            } catch (e: Exception) {
                // There is nothing left to do for it.
            }
        }
    }

    /** Old Androids throw more than an [IOException] when another thread closes the socket. */
    private class Guarded(private val input: InputStream) : Body() {
        override fun read(into: ByteArray, at: Int, count: Int): Int = try {
            input.read(into, at, count)
        } catch (e: RuntimeException) {
            throw IOException(e)
        }
    }

    private companion object {
        const val DETOURS = 8
        const val PACKING = "Accept-Encoding"
        val MOVED = setOf(301, 302, 303, 307, 308)
    }
}
