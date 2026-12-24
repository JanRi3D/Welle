package me.ri3d.welle.net

import me.ri3d.welle.audio.RadioText

/** Reads ID3 tags, which some stations put between the frames to name the song. */
internal object Id3 {
    /** The bytes that are needed to know the [size] of a tag. */
    const val HEADER = 10

    fun startsAt(data: ByteArray, at: Int) =
        data[at] == 'I'.code.toByte() && data[at + 1] == 'D'.code.toByte() && data[at + 2] == '3'.code.toByte()

    /** All bytes of the tag that starts here, or 0 if none does. */
    fun size(data: ByteArray, at: Int): Int {
        if (!startsAt(data, at) || (6..9).any { data[at + it] < 0 }) return 0
        val footer = if (data[at + 5].toInt() and 0x10 != 0) HEADER else 0
        return HEADER + sevens(data, at + 6) + footer
    }

    /** The title and the artist, if the tag names them. */
    fun song(tag: ByteArray): RadioText? {
        val version = tag[3].toInt()
        val short = version == 2
        var at = HEADER
        // An extended header has nothing that matters here.
        if (!short && tag[5].toInt() and 0x40 != 0 && tag.size >= at + 4) {
            at += (if (version == 4) sevens(tag, at) else eights(tag, at) + 4).coerceIn(0, tag.size)
        }
        var title = ""
        var artist = ""
        while (at + (if (short) 6 else 10) <= tag.size && tag[at] > 0) {
            val name = String(tag, at, if (short) 3 else 4, Charsets.ISO_8859_1)
            val size = when {
                short -> eights(tag, at + 2) and 0xffffff
                version == 4 -> sevens(tag, at + 4)
                else -> eights(tag, at + 4)
            }
            at += if (short) 6 else 10
            if (size < 0 || size > tag.size - at) break
            when (name) {
                "TIT2", "TT2" -> title = text(tag, at, size)
                "TPE1", "TP1" -> artist = text(tag, at, size)
            }
            at += size
        }
        return if (artist.isBlank()) Titles.read(title) else Titles.song(artist, title)
    }

    private fun text(tag: ByteArray, at: Int, size: Int): String {
        if (size < 2) return ""
        val text = when (tag[at].toInt()) {
            1 -> String(tag, at + 1, size - 1, Charsets.UTF_16)
            2 -> String(tag, at + 1, size - 1, Charsets.UTF_16BE)
            else -> Titles.decode(tag, at + 1, size - 1)
        }
        // Several values stand behind each other, each with an end of its own.
        return text.split('\u0000').firstOrNull { it.isNotBlank() }.orEmpty()
    }

    private fun sevens(data: ByteArray, at: Int) = (0..3).fold(0) { sum, i -> (sum shl 7) or (data[at + i].toInt() and 0x7f) }
    private fun eights(data: ByteArray, at: Int) = (0..3).fold(0) { sum, i -> (sum shl 8) or (data[at + i].toInt() and 0xff) }
}
