package me.ri3d.welle.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns the stations.json of Welle 1 into what [Library.read] takes, so that an update keeps the
 * stations and presets.
 */
object OldStations {
    /** Null if the text holds no stations. Entries that cannot be used are left out, whatever is wrong with them. */
    fun read(json: String): JSONObject? {
        val old = parseJson(json) ?: return null
        val dab = old.entries("dab")
        val web = old.entries("web")
        // The ids are made in the same way, but only those made here surely match what a scan finds.
        val ids = HashMap<String, String>()
        val stations = JSONArray()
        for ((entry, station) in dab.map { it to antenna(it) } + web.map { it to stream(it) }) {
            if (station == null) continue
            val id = station.getString("id")
            if (id !in ids.values) stations.put(station)
            ids[entry.optString("id", id)] = id
        }
        if (stations.length() == 0) return null
        val places = old.optJSONArray("presets") ?: JSONArray()
        val presets = List(places.length()) { ids[places.optString(it)] }
        // A station has one place only.
        val once = presets.mapIndexed { place, id -> id.takeIf { presets.indexOf(it) == place } }
        return JSONObject().put("version", 2).put("stations", stations).put("presets", JSONArray(once.map { it ?: JSONObject.NULL }))
    }

    private fun antenna(old: JSONObject): JSONObject? {
        val sid = if (old.has("sid")) old.optInt("sid") else old.text("id").removePrefix("dab:").toLongOrNull(16)?.toInt() ?: 0
        val spots = old.entries("locs").filter { it.optInt("khz") > 0 }.map {
            JSONObject().put("khz", it.optInt("khz")).put("ensemble", it.optInt("eid")).put("name", it.text("ens"))
        }
        // Without a frequency nothing can be tuned, and a scan finds the station again.
        if (sid == 0 || spots.isEmpty()) return null
        val id = Station.dabId(sid)
        return JSONObject().put("id", id).put("name", old.text("name").ifEmpty { id.removePrefix("dab:").uppercase() })
            .put("sid", sid).put("ecc", old.optInt("ecc")).put("scids", old.optInt("scids"))
            .put("plus", old.optBoolean("plus", true)).put("kbps", old.optInt("br")).put("missing", old.optBoolean("missing"))
            .put("spots", JSONArray(spots))
    }

    private fun stream(old: JSONObject): JSONObject? {
        val url = old.text("url")
        if (url.isEmpty()) return null
        return JSONObject().put("id", Station.webId(url)).put("name", old.text("name").ifEmpty { url }).put("url", url).put("icon", old.text("logo"))
    }

    /** Android gives "null" as the text of null. */
    private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name).trim()

    private fun JSONObject.entries(name: String): List<JSONObject> {
        val list = optJSONArray(name) ?: return emptyList()
        return List(list.length()) { list.optJSONObject(it) }.filterNotNull()
    }
}
