package me.ri3d.welle.net

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

/** Loads things from the web. All calls block, so never on the main thread. */
interface Http {
    /**
     * An answer, with its body still open. Header names are in small letters. [address] is where the
     * redirects led to. Closing also ends a body that never ends by itself, from any other thread.
     */
    class Reply(
        val status: Int,
        val headers: Map<String, String>,
        val body: InputStream,
        val address: String,
        private val closer: Closeable,
    ) : Closeable {
        val type get() = headers["content-type"].orEmpty().substringBefore(';').trim().lowercase()
        override fun close() = closer.close()
    }

    /** Follows redirects, also between http and https. Any status is an answer; only no answer at all is an error. */
    @Throws(IOException::class)
    fun get(url: String, headers: Map<String, String> = emptyMap(), timeoutMs: Int = 10_000): Reply
}
