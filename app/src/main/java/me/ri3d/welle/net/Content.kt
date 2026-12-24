package me.ri3d.welle.net

/** What comes from an address. Servers often say something else than they send, so the first bytes decide where they can. */
internal enum class Content {
    /** Sound, or bytes in which there may be some. */
    SOUND,
    PLAYLIST,

    /** A web page, or sound in a format that cannot be played here. */
    OTHER;

    companion object {
        private val listStarts = listOf("#EXT", "[playlist]", "http://", "https://", "File1=")
        private val foreignTypes = listOf("ogg", "opus", "flac", "webm", "matroska", "html")

        fun of(type: String, head: ByteArray): Content {
            val text = String(head, Charsets.ISO_8859_1).removePrefix("\u00ef\u00bb\u00bf").trimStart()
            return when {
                listStarts.any { text.startsWith(it, ignoreCase = true) } -> PLAYLIST
                text.startsWith("OggS") || text.startsWith("fLaC") -> OTHER
                // No text has such characters.
                head.any { it in 0..8 || it in 14..26 } -> if (foreignTypes.any { it in type }) OTHER else SOUND
                text.startsWith("<") || foreignTypes.any { it in type } -> OTHER
                type.startsWith("text/") || "url" in type || "pls" in type -> PLAYLIST
                else -> SOUND
            }
        }
    }
}
