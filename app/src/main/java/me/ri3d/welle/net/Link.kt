package me.ri3d.welle.net

import me.ri3d.welle.data.Loop
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong

/**
 * What one reception has to do with the network. It belongs to the thread that receives; only [stop] and
 * [watch] come from the main thread. After [stop] everything here ends with a [CancellationException].
 */
internal class Link(private val http: Http, private val loop: Loop, private val count: AtomicLong) {
    private var thread: Thread? = null
    private var reply: Http.Reply? = null
    private var stopped = false

    /** When the server that is connected last sent something. */
    @Volatile
    private var heardAt = NOTHING_TO_HEAR

    val now get() = loop.now

    /** Lets this thread do the work of the reception. */
    fun run(work: () -> Unit) {
        synchronized(this) {
            if (stopped) return
            thread = Thread.currentThread()
        }
        try {
            work()
        } catch (e: CancellationException) {
            // The listener chose something else.
        } finally {
            synchronized(this) { thread = null }
            Thread.interrupted() // It was not meant for what this thread does next.
        }
    }

    /** Does something that must neither happen after [stop] nor still be going on when it returns. */
    inline fun <T> unlessStopped(action: () -> T): T = synchronized(this) {
        if (stopped) throw CancellationException()
        action()
    }

    /** Asks a server. The reply has to be closed before the next question. */
    fun get(url: String, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
        unlessStopped {}
        val answer = orCancelled { http.get(url, headers, timeoutMs) }
        count.addAndGet(answer.headers.entries.sumOf { it.key.length + it.value.length + 4L })
        val body = UnpackedBody.of(answer, Watched(answer.body))
        try {
            unlessStopped {
                reply = answer
                heardAt = now
            }
        } catch (e: CancellationException) {
            answer.close()
            throw e
        }
        return Http.Reply(answer.status, answer.headers, body, answer.address) {
            synchronized(this) {
                reply = null
                heardAt = NOTHING_TO_HEAR
            }
            answer.close()
        }
    }

    /** Waits. What the server sends meanwhile stays where it is. */
    fun rest(ms: Long) {
        unlessStopped {}
        val isConnected = heardAt != NOTHING_TO_HEAR
        heardAt = NOTHING_TO_HEAR
        val over = CountDownLatch(1)
        loop.post { loop.later(ms) { over.countDown() } }
        try {
            over.await()
        } catch (e: InterruptedException) {
            throw CancellationException()
        }
        if (isConnected) heardAt = now
    }

    /** Leaves a server that has fallen silent, so that the next can be asked. To be called now and then. */
    fun watch() {
        synchronized(this) { if (now - heardAt > SILENCE) reply else null }?.close()
    }

    fun stop() {
        synchronized(this) {
            stopped = true
            thread?.interrupt()
            reply
        }?.close()
    }

    private inline fun <T> orCancelled(action: () -> T): T = try {
        action()
    } catch (e: IOException) {
        unlessStopped {}
        throw e
    }

    /** Notices and counts what comes over the network. */
    private inner class Watched(private val input: InputStream) : Body() {
        override fun read(into: ByteArray, at: Int, count: Int): Int {
            val n = orCancelled { input.read(into, at, count) }
            if (n > 0) this@Link.count.addAndGet(n.toLong())
            heardAt = now
            return n
        }
    }

    private companion object {
        const val SILENCE = 12_000
        const val NOTHING_TO_HEAR = Long.MAX_VALUE
    }
}
