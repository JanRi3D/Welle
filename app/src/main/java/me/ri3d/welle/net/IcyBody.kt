package me.ri3d.welle.net

import java.io.InputStream

/** Takes the texts out of a stream. The server puts one in after every [interval] bytes of sound. */
internal class IcyBody(
    private val input: InputStream,
    private val interval: Int,
    private val block: (String) -> Unit,
) : Body() {
    private var left = interval

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (left == 0) {
            if (!readBlock()) return -1
            left = interval
        }
        val n = input.read(into, at, minOf(count, left))
        if (n > 0) left -= n
        return n
    }

    /** False when the stream ends in it. */
    private fun readBlock(): Boolean {
        val length = input.read() * 16 // zero as long as nothing has changed
        if (length < 0) return false
        val bytes = ByteArray(length)
        var count = 0
        while (count < length) {
            val n = input.read(bytes, count, length - count)
            if (n < 0) return false
            count += n
        }
        if (length > 0) block(Titles.decode(bytes))
        return true
    }
}
