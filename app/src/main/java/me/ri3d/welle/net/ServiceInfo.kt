package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Station
import org.json.JSONArray
import org.json.JSONObject

/** The numbers under which a station is on the air on DAB. */
data class DabName(val ecc: Int, val ensemble: Int, val sid: Int, val scids: Int) {
    override fun toString() = "%x%02x.%04x.%04x.%x".format(sid shr 12, ecc, ensemble, sid, scids)

    /** How sure it is that this is [station]: 0 for not at all, 3 for exactly. */
    fun match(station: Station): Int = when {
        sid != station.sid || station.ecc != 0 && ecc != station.ecc -> 0
        scids != station.scids -> 1
        // Broadcasters forget to list the ensembles they were added to later.
        station.spots.none { it.ensembleId == ensemble } -> 2
        else -> 3
    }

    companion object {
        /** Reads "de0.10bc.d210.0": country and ECC, ensemble, service and component. Null for anything else. */
        fun read(text: String): DabName? {
            val parts = text.trim().split('.')
            if (parts.size < 4 || parts[2].length != 4) return null
            val numbers = parts.take(4).map { it.toIntOrNull(16) ?: return null }
            return DabName(numbers[0] and 0xFF, numbers[1], numbers[2], numbers[3])
        }
    }
}

/** A picture that a broadcaster offers as the logo of a station. Its size is 0 when that is not told. */
data class LogoLink(val url: String, val width: Int, val height: Int) {
    private val isSquare get() = width > 0 && Math.abs(width - height) * 20 <= width
    private val isSmall get() = maxOf(width, height) < SMALL

    /** How far the size is from [WANTED]. To enlarge a picture is worse than to make it smaller. */
    private val distance: Double
        get() = if (width >= WANTED) width / WANTED else WANTED / width * (WANTED / width)

    companion object {
        private const val WANTED = 320.0
        private const val SMALL = 96

        /** The square one closest to 320 pixels first, then the others from large to small. */
        val bestFirst: Comparator<LogoLink> = compareBy(
            { it.isSmall },
            { !it.isSquare },
            { if (it.isSquare) it.distance else -it.width.toDouble() * it.height },
        )
    }
}

/** An internet stream of a DAB station. [kbps] is 0 when that is not told. */
data class StreamLink(val url: String, val kind: Kind, val kbps: Int) {
    enum class Kind { AAC, MP3, HLS }

    /** What it needs. A stream that adapts itself needs no more than it is allowed to. */
    val rate get() = if (kbps == 0 && kind != Kind.HLS) USUAL else kbps

    /** How good it sounds: AAC does with two thirds of the data. */
    private val sound get() = if (kind == Kind.AAC) rate * 3 / 2 else rate

    companion object {
        private const val USUAL = 128

        /** The best one that needs no more data than [quality] stands for, or the one that needs the least. */
        fun choose(links: List<StreamLink>, quality: Quality): StreamLink? {
            // About 30, 60 and 145 MB an hour, with a little room for odd numbers.
            val most = when (quality) {
                Quality.LOW -> 72
                Quality.MEDIUM -> 136
                Quality.BEST -> 330
            }
            return links.filter { it.rate <= most }.maxWithOrNull(compareBy({ it.kind != Kind.HLS }, { it.sound }))
                ?: links.minByOrNull { it.rate }
        }

        /** What kind of stream it is, or null for one that Welle cannot play. */
        fun kindOf(mime: String, url: String): Kind? {
            val type = mime.substringBefore(';').trim().lowercase()
            val path = url.substringBefore('?').lowercase()
            return when {
                "mpegurl" in type -> Kind.HLS
                type in setOf("audio/mpeg", "audio/mp3", "audio/mpeg3", "audio/x-mpeg") -> Kind.MP3
                type.startsWith("audio/aac") || type == "audio/x-aac" -> Kind.AAC
                type.isNotEmpty() -> null
                path.endsWith(".m3u8") -> Kind.HLS
                path.endsWith(".aac") -> Kind.AAC
                path.endsWith(".mp3") -> Kind.MP3
                else -> null
            }
        }
    }
}

/** What a broadcaster tells about one of its stations. */
class ServiceInfo(val names: List<DabName>, val logos: List<LogoLink>, val streams: List<StreamLink>) {
    fun match(station: Station): Int = names.maxOfOrNull { it.match(station) } ?: 0

    /** One line of text. */
    fun write(): String = JSONObject()
        .put("names", JSONArray(names.map { it.toString() }))
        .put("logos", JSONArray(logos.map { JSONArray(listOf(it.url, it.width, it.height)) }))
        .put("streams", JSONArray(streams.map { JSONArray(listOf(it.url, it.kind.name, it.kbps)) }))
        .toString()

    companion object {
        /** Reads what [write] gave. */
        @Throws(org.json.JSONException::class)
        fun read(line: String): ServiceInfo {
            val json = JSONObject(line)
            fun arrays(key: String) = json.getJSONArray(key).let { list -> List(list.length()) { list.getJSONArray(it) } }
            val names = json.getJSONArray("names")
            return ServiceInfo(
                List(names.length()) { DabName.read(names.getString(it)) }.filterNotNull(),
                arrays("logos").map { LogoLink(it.getString(0), it.getInt(1), it.getInt(2)) },
                arrays("streams").mapNotNull { link ->
                    StreamLink.Kind.values().find { it.name == link.getString(1) }?.let { StreamLink(link.getString(0), it, link.getInt(2)) }
                },
            )
        }
    }
}
