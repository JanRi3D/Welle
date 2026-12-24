package me.ri3d.welle.data

import android.util.Log
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** What a scan does with the stations that are already there. */
enum class ScanMode { ADD, RENEW, START_OVER }

/** The stations, the presets and the kept songs. For the main thread; [save] may take its work elsewhere. */
class Library(private val file: File?, private val save: (() -> Unit) -> Unit = { it() }) {
    private val byId = LinkedHashMap<String, Station>()
    private val slots = arrayOfNulls<String>(SLOTS)

    /** A to Z, without regard to capitals and accents. */
    var stations: List<Station> = emptyList()
        private set

    /** Station ids by place, null where a place is free. */
    val presets: List<String?> get() = slots.toList()

    /** The newest first. */
    var songs: List<Song> = emptyList()
        private set

    val changes = Changes<Library>()

    operator fun get(id: String?): Station? = byId[id]

    /** The place of a station, or -1. A station has one place only. */
    fun slotOf(id: String?): Int = if (id == null) -1 else slots.indexOf(id)

    /** The first free place among the first [room], or -1. */
    fun freeSlot(room: Int): Int = slots.take(room).indexOf(null)

    /** Saves a station as a preset. If it already was one, it moves. */
    fun setPreset(slot: Int, id: String) {
        clearPreset(id)
        slots[slot] = id
        dropMissing()
        changed()
    }

    fun clearSlot(slot: Int) {
        slots[slot] = null
        dropMissing()
        changed()
    }

    /** Takes a preset out and puts it in at another place; those in between move up. */
    fun movePreset(from: Int, to: Int) {
        val order = slots.toMutableList()
        order.add(to, order.removeAt(from))
        for (i in order.indices) slots[i] = order[i]
        changed()
    }

    fun add(station: Station) {
        byId[station.id] = station
        changed()
    }

    fun remove(id: String) {
        byId.remove(id)
        clearPreset(id)
        changed()
    }

    fun keep(song: Song) {
        songs = listOf(song) + songs.filterNot { it.title == song.title && it.artist == song.artist }
        changed()
    }

    fun forget(song: Song) {
        songs = songs - song
        changed()
    }

    fun isKept(song: Song?): Boolean = song != null && songs.any { it.title == song.title && it.artist == song.artist }

    /** Takes over the result of a finished scan and tells how many stations are new. */
    fun merge(found: List<Station>, mode: ScanMode): Int {
        val fresh = found.count { it.id !in byId }
        val known = if (mode == ScanMode.ADD) HashMap(byId) else emptyMap()
        val before = byId.values.filter { !it.isWeb }
        if (mode == ScanMode.START_OVER) slots.fill(null)
        for (station in before) when {
            mode == ScanMode.ADD -> Unit
            station.id in slots -> byId[station.id] = station.copy(missing = true)
            else -> byId.remove(station.id)
        }
        for (station in found) {
            // Nothing is taken away: the frequencies of the last journey still count, after those found now.
            val spots = station.spots + known[station.id]?.spots.orEmpty().filter { old -> station.spots.none { it.khz == old.khz } }
            byId[station.id] = station.copy(missing = false, spots = spots)
        }
        changed()
        return fresh
    }

    private fun clearPreset(id: String) {
        val old = slots.indexOf(id)
        if (old >= 0) slots[old] = null
    }

    /** A station that no scan finds is only worth keeping as a preset. */
    private fun dropMissing() {
        byId.values.filter { it.missing && it.id !in slots }.forEach { byId.remove(it.id) }
    }

    private fun sort() {
        // Most changes are about presets and songs.
        if (stations.size == byId.size && stations.all { byId[it.id] === it }) return
        stations = byId.values.map { Station.plain(it.name) to it }.sortedWith(compareBy({ it.first }, { it.second.id })).map { it.second }
    }

    private fun changed() {
        sort()
        if (file != null) {
            // Nobody changes these any more, so the rest can be done elsewhere.
            val stations = byId.values.toList()
            val presets = presets
            val songs = songs
            save {
                try {
                    replace(file, write(stations, presets, songs).toString())
                } catch (e: IOException) {
                    // The storage may be full. The next change tries again.
                    Log.w("Welle", "Stations are not saved: $e")
                }
            }
        }
        changes.tell(this)
    }

    // Saving

    fun load() {
        if (file?.isFile != true) return
        try {
            take(parseJson(file.readText()) ?: throw JSONException("Damaged"))
            sort()
        } catch (e: JSONException) {
            setAside(file, e)
        } catch (e: IOException) {
            setAside(file, e)
        }
    }

    /** A damaged file must not keep the radio from starting. It stays there under another name. */
    private fun setAside(file: File, reason: Exception) {
        Log.w("Welle", "Stations cannot be read: $reason")
        val aside = File(file.path + ".damaged")
        aside.delete()
        file.renameTo(aside)
    }

    /** Everything as JSON, also for a backup. */
    fun write(): JSONObject = write(byId.values, presets, songs)

    private fun write(stations: Collection<Station>, presets: List<String?>, songs: List<Song>): JSONObject = JSONObject()
        .put("version", 2)
        .put("stations", JSONArray(stations.map(::write)))
        .put("presets", JSONArray(presets.map { it ?: JSONObject.NULL }))
        .put("songs", JSONArray(songs.map {
            JSONObject().put("title", it.title).put("artist", it.artist).put("station", it.station).put("at", it.at)
        }))

    /** Replaces everything by what [write] gave. */
    fun read(json: JSONObject) {
        take(json)
        changed()
    }

    private fun take(json: JSONObject) {
        val list = json.getJSONArray("stations").objects().map(::station)
        val places = json.getJSONArray("presets")
        val kept = json.optJSONArray("songs")?.objects().orEmpty()
            .map { Song(it.getString("title"), it.optString("artist"), it.optString("station"), it.optLong("at")) }
        byId.clear()
        list.associateByTo(byId) { it.id }
        for (i in slots.indices) slots[i] = if (i < places.length() && !places.isNull(i)) places.getString(i).takeIf { it in byId } else null
        songs = kept
    }

    private fun write(station: Station): JSONObject {
        val json = JSONObject().put("id", station.id).put("name", station.name)
        if (station.isWeb) return json.put("url", station.url).put("icon", station.icon)
        return json.put("sid", station.sid).put("ecc", station.ecc).put("scids", station.scids)
            .put("plus", station.plus).put("kbps", station.kbps).put("missing", station.missing)
            .put("spots", JSONArray(station.spots.map {
                JSONObject().put("khz", it.khz).put("ensemble", it.ensembleId).put("name", it.ensemble)
            }))
    }

    private fun station(json: JSONObject): Station = if (json.has("url")) {
        Station(json.getString("id"), json.getString("name"), Source.WEB, url = json.getString("url"), icon = json.optString("icon"))
    } else {
        Station(
            json.getString("id"), json.getString("name"), Source.DAB,
            sid = json.getInt("sid"), ecc = json.optInt("ecc"), scids = json.optInt("scids"),
            plus = json.optBoolean("plus", true), kbps = json.optInt("kbps"), missing = json.optBoolean("missing"),
            spots = json.getJSONArray("spots").objects().map { Spot(it.getInt("khz"), it.getInt("ensemble"), it.optString("name")) },
        )
    }

    companion object {
        /** Five pages of twelve. */
        const val SLOTS = 60

        private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

        /** Either the old or the new file is there, never half of one. */
        fun replace(file: File, text: String) {
            val draft = File(file.path + ".new")
            draft.outputStream().use {
                it.write(text.toByteArray())
                it.fd.sync()
            }
            if (!draft.renameTo(file)) {
                file.delete()
                draft.renameTo(file)
            }
        }
    }
}
