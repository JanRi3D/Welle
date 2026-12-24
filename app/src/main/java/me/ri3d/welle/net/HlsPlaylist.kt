package me.ri3d.welle.net

import me.ri3d.welle.data.Quality

/**
 * A playlist of HTTP Live Streaming (RFC 8216), as far as radio needs it. It either offers the station in
 * several [variants], each with a playlist of its own, or lists the [segments] that can be loaded right now.
 */
internal class HlsPlaylist private constructor(
    val variants: List<Variant>,
    /** Of a station that lists hours only the last ones. */
    val segments: List<Segment>,
    /** No segment is longer, so a new one comes at least this often. */
    val targetMs: Long,
    /** Nothing will follow. */
    val ended: Boolean,
    /** The server can leave out what is old, if it is asked to. */
    val canSkip: Boolean,
) {
    class Variant(val url: String, val kbps: Int, val codecs: String, val kind: Kind)

    enum class Kind {
        SOUND,

        /** The sound of a film, which can be had alone. The bit rate is still that of the film. */
        SOUNDTRACK,
        FILM,
    }

    class Segment(
        val number: Long,
        val file: Part,
        val ms: Long,
        val title: String,
        /** It does not go on where the one before ended, perhaps not even in the same format. */
        val isCut: Boolean,
        val key: Key?,
        /** The start of the file, if the segments themselves have none. */
        val start: Part?,
        val startKey: Key?,
    ) {
        /** Reloaded playlists may put other servers and passwords into the address. */
        fun isSameAs(other: Segment) = number == other.number && file.from == other.file.from && file.name == other.file.name
    }

    /** A file, or [length] bytes [from] somewhere in it. */
    class Part(private val base: Address?, val link: String, val from: Long, val length: Long) {
        val url get() = base?.resolve(link)?.toString().orEmpty()
        val name get() = link.substringBefore('?').substringAfterLast('/')

        override fun equals(other: Any?) = other is Part && link == other.link && from == other.from && length == other.length
        override fun hashCode() = link.hashCode()
    }

    /** [url] is empty if the segment is locked in a way that cannot be opened here. */
    class Key(val url: String, private val start: ByteArray?) {
        /** What the decryption begins with. If the playlist does not say it, that is the number of the segment. */
        fun startOf(segment: Segment): ByteArray =
            start ?: ByteArray(16) { i -> if (i < 8) 0 else (segment.number shr 8 * (15 - i)).toByte() }
    }

    /** The variants that can be played, the best for a quality first. If several servers offer it, [turn] goes through them. */
    fun inOrder(quality: Quality, turn: Int): List<Variant> {
        val playable = variants.filter { variant -> UNPLAYABLE.none { it in variant.codecs } }.ifEmpty { variants }
        val kind = playable.minOfOrNull { it.kind } ?: return playable
        val offered = playable.filter { it.kind == kind }
        val rates = offered.map { it.kbps }
        val rate = if (kind == Kind.FILM) rates.min() else Rates.choose(rates, quality)
        val best = offered.filter { it.kbps == rate }
        val first = turn % best.size
        return best.drop(first) + best.take(first) + (offered - best.toSet()).sortedBy { Math.abs(it.kbps - rate) }
    }

    /** Goes through the lines. */
    private class Reader(private val base: Address?) {
        private val offers = ArrayList<Pair<String, Map<String, String>>>()
        private val soundtracks = HashMap<String, String>()
        private val segments = ArrayList<Segment>()
        private var number = 0L
        private var targetMs = 0L
        private var ended = false
        private var canSkip = false
        private var key: Key? = null
        private var start: Part? = null
        private var startKey: Key? = null
        private var last: Part? = null

        // What the lines before an address say about it
        private var offer: Map<String, String>? = null
        private var ms: Long? = null
        private var title = ""
        private var range: String? = null
        private var isCut = false
        private var isGap = false

        fun read(line: String) {
            if (line.startsWith("#")) readTag(line.substringBefore(':'), line.substringAfter(':', ""))
            else if (line.isNotEmpty()) readAddress(line)
        }

        /** Passes over a segment that is of no use any more. */
        fun skip() {
            number++
            isCut = false
            isGap = false
        }

        private fun readTag(name: String, value: String) {
            when (name) {
                "#EXT-X-STREAM-INF" -> offer = attributes(value)
                "#EXT-X-MEDIA" -> attributes(value).let {
                    val url = resolve(it["URI"])
                    val group = it["GROUP-ID"].orEmpty()
                    if (it["TYPE"] == "AUDIO" && url != null && (group !in soundtracks || it["DEFAULT"] == "YES")) soundtracks[group] = url
                }
                "#EXT-X-TARGETDURATION" -> targetMs = millis(value) ?: 0
                "#EXT-X-MEDIA-SEQUENCE" -> number = value.trim().toLongOrNull() ?: 0
                "#EXT-X-SERVER-CONTROL" -> canSkip = "CAN-SKIP-UNTIL" in value
                "#EXT-X-SKIP" -> number += attributes(value)["SKIPPED-SEGMENTS"]?.toLongOrNull() ?: 0
                "#EXTINF" -> {
                    ms = millis(value.substringBefore(','))
                    title = value.substringAfter(',', "").trim()
                }
                "#EXT-X-BYTERANGE" -> range = value
                "#EXT-X-DISCONTINUITY" -> isCut = true
                "#EXT-X-GAP" -> isGap = true
                "#EXT-X-KEY" -> key = key(attributes(value))
                "#EXT-X-MAP" -> attributes(value).let { said ->
                    start = said["URI"]?.let { part(it, said["BYTERANGE"], null) }
                    startKey = key
                }
                "#EXT-X-ENDLIST" -> ended = true
            }
        }

        private fun readAddress(link: String) {
            if (segments.size + offers.size == MOST) throw NoRadio("A playlist without an end")
            val said = offer
            if (said != null) {
                resolve(link)?.let { offers += it to said }
            } else {
                val file = part(link, range, last)
                if (!isGap) segments += Segment(number, file, ms ?: targetMs, title, isCut, key, start, startKey)
                last = file
                number++
            }
            offer = null
            ms = null
            title = ""
            range = null
            isCut = false
            isGap = false
        }

        fun result(): HlsPlaylist {
            val longest = segments.maxOfOrNull { it.ms } ?: 0
            // What is left out would have to be remembered if it could have keys in it.
            val isPlain = segments.all { it.key == null && it.start == null }
            return HlsPlaylist(offers.map { (url, said) -> variant(url, said) }, segments, maxOf(targetMs, longest).coerceIn(1000, 60_000), ended, canSkip && isPlain)
        }

        private fun variant(url: String, said: Map<String, String>): Variant {
            val kbps = ((said["AVERAGE-BANDWIDTH"] ?: said["BANDWIDTH"])?.toIntOrNull() ?: 0) / 1000
            val codecs = said["CODECS"].orEmpty().lowercase()
            val isFilm = "RESOLUTION" in said || PICTURES.any { it in codecs }
            val soundtrack = soundtracks[said["AUDIO"]]
            return when {
                !isFilm -> Variant(url, kbps, codecs, Kind.SOUND)
                soundtrack != null -> Variant(soundtrack, kbps, codecs, Kind.SOUNDTRACK)
                else -> Variant(url, kbps, codecs, Kind.FILM)
            }
        }

        private fun key(said: Map<String, String>): Key? {
            if (said["METHOD"] == "NONE") return null
            val isPlain = said["METHOD"] == "AES-128" && (said["KEYFORMAT"] ?: "identity") == "identity"
            return Key(if (isPlain) resolve(said["URI"]).orEmpty() else "", said["IV"]?.let(::bytes))
        }

        /** [range] is "length@from". Without a place, a part begins where the one [before] it ended. */
        private fun part(link: String, range: String?, before: Part?): Part {
            val length = range?.substringBefore('@')?.trim()?.toLongOrNull() ?: return Part(base, link, 0, -1)
            val from = range.substringAfter('@', "").trim().toLongOrNull()
                ?: before?.takeIf { it.link == link }?.let { it.from + it.length }
            return Part(base, link, from ?: 0, length)
        }

        private fun resolve(link: String?): String? = link?.let { base?.resolve(it)?.toString() }

        /** "0x1F..." as sixteen bytes. */
        private fun bytes(hex: String): ByteArray {
            val digits = hex.drop(2).padStart(32, '0').takeLast(32)
            return ByteArray(16) { (digits.substring(it * 2, it * 2 + 2).toIntOrNull(16) ?: 0).toByte() }
        }

        private fun millis(seconds: String): Long? = seconds.trim().toDoubleOrNull()?.let { Math.round(it * 1000).coerceIn(0, HOUR) }

        private fun attributes(line: String): Map<String, String> =
            attribute.findAll(line).associate { it.groupValues[1] to it.groupValues[2].removeSurrounding("\"").trim() }
    }

    companion object {
        private val attribute = Regex("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)")
        private val UNPLAYABLE = listOf("ac-3", "ec-3", "ac-4", "opus", "flac", "alac", "mp4a.40.42")
        private val PICTURES = listOf("avc", "hvc", "hev", "dvh", "vp8", "vp0", "av01", "mp4v")

        /** So many segments of a live station are more than enough, however short they are. */
        private const val USEFUL = 200

        /** Many hours of a programme that is over. More would only fill the memory. */
        private const val MOST = 20_000
        private const val HOUR = 3_600_000L

        @Throws(NoRadio::class)
        fun read(text: String, base: String): HlsPlaylist {
            val reader = Reader(Address.of(base))
            val useful = firstUseful(text)
            var at = if (text.startsWith('\uFEFF')) 1 else 0
            while (at < text.length) {
                val end = text.indexOf('\n', at).let { if (it < 0) text.length else it }
                when {
                    at >= useful -> reader.read(text.substring(at, end).trim())
                    text.startsWith("#EXTINF", at) || text.startsWith("#EXT-X-PROGRAM", at) -> Unit
                    text[at] == '#' -> reader.read(text.substring(at, end).trim())
                    text[at] > ' ' -> reader.skip()
                }
                at = end + 1
            }
            return reader.result()
        }

        /** Some stations list five hours, which is a lot to read every few seconds. Finds the place where the last segments begin. */
        private fun firstUseful(text: String): Int {
            if (text.length < 30_000 || "#EXT-X-ENDLIST" in text || "#EXT-X-BYTERANGE" in text) return 0
            var count = 0
            var end = text.length
            while (end > 0) {
                val at = text.lastIndexOf('\n', end - 1) + 1
                if (at < end && text[at] > ' ' && text[at] != '#' && ++count > USEFUL) return end
                end = at - 1
            }
            return 0
        }
    }
}
