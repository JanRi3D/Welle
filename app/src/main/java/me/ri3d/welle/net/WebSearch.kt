package me.ri3d.welle.net

import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Station

/** A web station that can be added. */
data class WebHit(val name: String, val url: String, val icon: String = "") {
    /** "ice1.somafm.com" */
    val host: String get() = Address.of(url)?.host ?: url

    fun station() = Station.web(name, url, icon)
}

data class Playlist(val name: String, val stations: List<WebHit>)

/** Finds web stations. For the main thread; the answers come there, too. A new question silences the one before. */
interface WebSearch {
    /** [country] is a code such as "DE", [genre] a tag such as "jazz"; empty means all. The answer is null when the service cannot be reached. */
    fun find(name: String, country: String, genre: String, done: (List<WebHit>?) -> Unit)

    /** Reads an M3U or PLS file. Null when it is none or cannot be loaded. */
    fun open(address: String, done: (Playlist?) -> Unit)
    fun open(file: PickedFile, done: (Playlist?) -> Unit)

    /** Connects for a moment to see whether a station can be played. */
    fun test(station: Station, done: (StreamInfo?) -> Unit)

    fun cancel()

    companion object {
        /** The web address that was typed, or null if it can be none. The [scheme] may be missing, as typing is a nuisance in a car. */
        fun address(typed: String, scheme: String = "http://"): String? {
            val text = typed.trim()
            if ("://" in text) return text.takeIf { Address.of(it) != null }
            return (scheme + text).takeIf { Address.of(it)?.host.orEmpty().any { c -> c == '.' || c == ':' } }
        }
    }
}

/** Finds the internet stream of a DAB station, as its broadcaster publishes it. */
interface OnlineStations {
    /** The address, or null when there is none. Known answers come at once. On the main thread. */
    fun address(station: Station, done: (String?) -> Unit)
}
