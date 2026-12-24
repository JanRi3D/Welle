package me.ri3d.welle.data

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Everything in a stream, or null if it is longer than [limit] bytes. */
internal fun InputStream.readUpTo(limit: Int): ByteArray? {
    val all = ByteArrayOutputStream()
    val part = ByteArray(8192)
    while (true) {
        val n = read(part)
        if (n < 0) return all.toByteArray()
        all.write(part, 0, n)
        if (all.size() > limit) return null
    }
}

/** The text of a file, however an editor saved it: as UTF-8 with or without a mark at the start, or as UTF-16. */
internal fun textOf(bytes: ByteArray): String {
    val mark = bytes.take(2)
    val wide = mark == listOf(0xFE.toByte(), 0xFF.toByte()) || mark == listOf(0xFF.toByte(), 0xFE.toByte())
    return String(bytes, if (wide) Charsets.UTF_16 else Charsets.UTF_8).removePrefix("\uFEFF")
}

/** The first [count] characters, but without half of one at the end: little pictures are made of two. */
internal fun String.begin(count: Int): String = take(count).trimEnd(Char::isHighSurrogate)

/** What was pasted may have line breaks in it, which would not fit in a line of a list. */
internal fun String.inOneLine(): String = split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

/** Reads JSON from a file that may be damaged or made to do harm. Null if that does not work. */
internal fun parseJson(text: String): JSONObject? = try {
    JSONObject(text)
} catch (e: Exception) {
    null // Android also throws NumberFormatException here.
} catch (e: VirtualMachineError) {
    null // Thousands of brackets within each other, or more than fits into the memory.
}
