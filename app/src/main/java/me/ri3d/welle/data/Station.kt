package me.ri3d.welle.data

import java.security.MessageDigest
import java.text.Normalizer

enum class Source { DAB, WEB }

/** A frequency that carries a DAB station. */
data class Spot(val khz: Int, val ensembleId: Int, val ensemble: String)

data class Station(
    /** Stays the same over scans and restarts, see [dabId] and [webId]. */
    val id: String,
    val name: String,
    val source: Source,
    // DAB: service, country and component id together name a station worldwide.
    val sid: Int = 0,
    val ecc: Int = 0,
    val scids: Int = 0,
    /** DAB+ sends AAC, the older DAB sends MPEG Layer II. */
    val plus: Boolean = true,
    val kbps: Int = 0,
    val spots: List<Spot> = emptyList(),
    /** The last scan did not find it. It is only still here because it is a preset. */
    val missing: Boolean = false,
    // Web radio.
    val url: String = "",
    val icon: String = "",
) {
    val isWeb get() = source == Source.WEB

    companion object {
        fun dabId(sid: Int) = "dab:" + Integer.toHexString(sid)

        fun webId(url: String): String {
            val hash = MessageDigest.getInstance("SHA-1").digest(url.toByteArray())
            return "web:" + hash.take(6).joinToString("") { "%02x".format(it) }
        }

        fun web(name: String, url: String, icon: String = "") =
            Station(webId(url), name, Source.WEB, url = url, icon = icon)

        /** For sorting and searching: small letters without accents. */
        fun plain(text: String): String {
            // Most names have none, and looking for them takes long when hundreds are sorted.
            if (text.all { it < '\u0080' }) return text.lowercase()
            return Normalizer.normalize(text, Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()
        }
    }
}

/** A song the listener wants to remember. */
data class Song(val title: String, val artist: String, val station: String, val at: Long)
