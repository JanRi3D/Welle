package me.ri3d.welle.net

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** Fails when more than [left] bytes come, or when they take longer than [ms], so that nobody waits for a source without an end. */
internal class Bounded(source: InputStream, private var left: Long, ms: Long) : FilterInputStream(source) {
    private val end = System.nanoTime() + ms * 1_000_000

    override fun read(): Int = super.read().also { if (it >= 0) count(1) }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = super.read(buffer, offset, length).also(::count)

    /** Everything at once, for things that fit into memory. */
    fun all(): ByteArray = try {
        readBytes()
    } catch (e: OutOfMemoryError) {
        throw IOException("No memory left")
    }

    private fun count(bytes: Int) {
        left -= bytes
        if (left < 0) throw IOException("Too much data")
        if (System.nanoTime() > end) throw IOException("Too slow")
    }
}
