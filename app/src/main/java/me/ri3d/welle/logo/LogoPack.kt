package me.ri3d.welle.logo

import android.util.Log
import me.ri3d.welle.data.Station
import me.ri3d.welle.data.parseJson
import me.ri3d.welle.data.textOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A set of logos in one file: a ZIP with the pictures and with index.json, which tells the station of each picture.
 *
 * It may come from anywhere. So the names in it are only compared and never used as paths, and it is given up when it
 * unpacks to more than [most] bytes.
 */
internal class LogoPack(private val open: () -> InputStream, private val most: Long = 300_000_000) {
    private class Picture(val id: String, val name: String, val file: String)

    /**
     * Which file is for which of the [stations]: the one with the same id, or else with the same name. Null when this
     * is no pack of logos.
     */
    @Throws(IOException::class)
    fun match(stations: List<Station>): Map<String, List<Station>>? {
        val pictures = index() ?: return null
        val byId = pictures.associateBy { it.id }
        val byName = pictures.associateBy { Station.plain(it.name).trim() } - ""
        return stations.groupBy { (byId[it.id] ?: byName[Station.plain(it.name).trim()])?.file ?: "" } - ""
    }

    /** Reads the [wanted] files, one after the other. Those that are much too large for a logo are left out. */
    @Throws(IOException::class)
    fun read(wanted: Set<String>, each: (file: String, data: ByteArray) -> Unit) = walk { file, content ->
        if (file in wanted) content.all()?.let { each(file, it) }
        true
    }

    private fun index(): List<Picture>? {
        var found: List<Picture>? = null
        walk { file, content ->
            // Whoever packs a folder by hand often packs the folder itself, too.
            if (file.substringAfterLast('/') == INDEX) found = content.all()?.let { pictures(it, file.removeSuffix(INDEX)) }
            found == null
        }
        return found
    }

    private fun pictures(json: ByteArray, folder: String): List<Picture>? {
        val list = parseJson(textOf(json))?.optJSONArray("stations") ?: return null
        return List(list.length()) { list.optJSONObject(it) }.filterNotNull().filter { it.optString("file").isNotEmpty() }.map {
            Picture(it.optString("id"), it.optString("name"), folder + plain(it.optString("file")))
        }
    }

    /** Shows each file to [each], until that says false. */
    private fun walk(each: (file: String, content: Content) -> Boolean) {
        open().use { source ->
            // It is not closed itself: on Android 4 that never ends when the rest of a file is missing.
            val zip = ZipInputStream(source.buffered())
            val content = Content(zip)
            repeat(MOST_FILES) {
                val entry = zip.nextEntry ?: return
                if (!entry.isDirectory && !each(plain(entry.name), content)) return
                // The ZIP would read the rest of a file by itself, but without any limit.
                content.skip()
            }
            throw IOException("More than $MOST_FILES files")
        }
    }

    private fun plain(name: String) = name.replace('\\', '/').removePrefix("./")

    /** What is in the files. A few bytes of a ZIP can become gigabytes, so all files together have a limit. */
    private inner class Content(private val zip: InputStream) {
        private val part = ByteArray(16_384)
        private var left = most

        private fun next(): Int {
            repeat(MOST_PAUSES) {
                val n = zip.read(part)
                left -= n
                if (left < 0) throw IOException("More than $most bytes")
                if (n != 0) return n
            }
            // Where a file was cut off, Android 4 gives nothing again and again.
            throw EOFException("The pack is not complete")
        }

        /** The whole file, or null when it is too large for a picture. */
        fun all(): ByteArray? = try {
            val out = ByteArrayOutputStream()
            var n = next()
            while (n >= 0 && out.size() + n <= MOST_IN_FILE) {
                out.write(part, 0, n)
                n = next()
            }
            if (n < 0) out.toByteArray() else null
        } catch (e: OutOfMemoryError) {
            null
        }

        fun skip() {
            while (next() >= 0) Unit
        }
    }

    companion object {
        private const val INDEX = "index.json"
        private const val MOST_FILES = 5_000
        private const val MOST_IN_FILE = 3_000_000
        private const val MOST_PAUSES = 100

        /** Writes the logos of the [stations] that have one. [out] stays open. */
        @Throws(IOException::class)
        fun write(out: OutputStream, stations: List<Station>, logo: (Station) -> File?) {
            val zip = ZipOutputStream(out)
            // The pictures are packed already.
            zip.setLevel(Deflater.NO_COMPRESSION)
            val logos = stations.mapNotNull { station -> logo(station)?.let { station to it } }
            // The index comes first, so that whoever reads it need not go through all the pictures before.
            val index = logos.map { (station) -> JSONObject().put("id", station.id).put("name", station.name).put("file", nameOf(station)) }
            zip.add(INDEX, JSONObject().put("stations", JSONArray(index)).toString(1).toByteArray())
            for ((station, file) in logos) {
                val data = try {
                    file.readBytes()
                } catch (e: IOException) {
                    Log.w("Welle", "A logo is missing in the pack: $e")
                    continue
                }
                zip.add(nameOf(station), data)
            }
            zip.finish()
            zip.flush()
        }

        private fun nameOf(station: Station) = LogoFolder.key(station.id) + ".png"

        private fun ZipOutputStream.add(name: String, data: ByteArray) {
            putNextEntry(ZipEntry(name))
            write(data)
            closeEntry()
        }
    }
}
