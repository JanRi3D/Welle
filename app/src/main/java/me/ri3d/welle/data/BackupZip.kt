package me.ri3d.welle.data

import android.util.Log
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

/** What a backup says about itself, and the settings. [at] is when it was made, in milliseconds since 1970. */
internal class BackupNote(val at: Long, val stations: Int, val presets: Int, val settings: Map<String, String>) {
    fun write(): JSONObject {
        val all = JSONObject()
        for ((name, value) in settings) all.put(name, value)
        return JSONObject().put("version", VERSION).put("date", at).put("stations", stations).put("presets", presets).put("settings", all)
    }

    companion object {
        /** Of the note and of the library. A higher one comes from a later Welle that writes them in another way. */
        const val VERSION = 2

        /** Null if it is no note or one from a later Welle. */
        fun read(json: JSONObject?): BackupNote? {
            if (json == null || json.optInt("version") !in 1..VERSION || !json.has("date")) return null
            val all = json.optJSONObject("settings") ?: return null
            return BackupNote(json.optLong("date"), json.optInt("stations"), json.optInt("presets"), all.keys().asSequence().associateWith { all.optString(it) })
        }
    }
}

/**
 * The file of a backup: a ZIP with backup.json, the folders themes and logos, the listener's own
 * picture, and library.json. The note comes first, so that a look at it is quick. The library comes
 * last, so that a file that was cut off has none and is refused.
 */
internal object BackupZip {
    private const val NOTE = "backup.json"
    private const val THEMES = "themes"
    private const val LOGOS = "logos"
    private const val PICTURE = "picture"
    private const val LIBRARY = "library.json"

    // More than a backup ever needs, but not so much that a file made to do harm fills the device.
    private const val MOST_FILES = 5000
    private const val MOST_BYTES = 150_000_000
    private const val MOST_TEXT = 4_000_000

    fun write(out: OutputStream, note: BackupNote, library: JSONObject, themes: File, logos: File, picture: File) {
        val zip = ZipOutputStream(out)
        zip.setLevel(Deflater.BEST_SPEED) // Nearly all of it is pictures, which do not get smaller.
        // A backup that could not be read again would be none. There has to be room for the note and the library.
        var files = 2
        var bytes = 2L * MOST_TEXT
        var left = 0

        fun text(name: String, json: JSONObject) {
            val text = json.toString().toByteArray()
            if (text.size > MOST_TEXT) throw IOException("$name is too long")
            zip.putNextEntry(ZipEntry(name))
            zip.write(text)
            zip.closeEntry()
        }

        fun file(name: String, file: File) {
            if (files == MOST_FILES || bytes + file.length() > MOST_BYTES) {
                left++
                return
            }
            files++
            bytes += file.length()
            val input = try {
                file.inputStream()
            } catch (e: IOException) {
                return // It went away since the folder was read.
            }
            input.use {
                zip.putNextEntry(ZipEntry(name))
                it.copyTo(zip)
                zip.closeEntry()
            }
        }

        text(NOTE, note.write())
        filesIn(themes).forEach { file("$THEMES/${it.name}", it) }
        if (picture.isFile) file(PICTURE, picture)
        filesIn(logos).forEach { file("$LOGOS/${it.name}", it) }
        text(LIBRARY, library)
        zip.finish()
        if (left > 0) Log.w("Welle", "$left files did not fit in the backup")
    }

    /** Reads the note only. Null if the file is no backup that this Welle can read. */
    @Throws(IOException::class)
    fun note(input: InputStream): BackupNote? {
        val zip = Bounded(input)
        while (true) {
            val name = zip.next() ?: return null
            if (name == NOTE) return BackupNote.read(parseJson(zip.text()))
            zip.pass(null)
        }
    }

    class Content(val note: BackupNote, val library: JSONObject)

    /**
     * Puts the files into [themes], [logos] and [picture], none of which may exist, and gives the rest.
     * It refuses a file in which anything is wrong.
     */
    @Throws(IOException::class)
    fun unpack(input: InputStream, themes: File, logos: File, picture: File): Content {
        val zip = Bounded(input)
        var note: BackupNote? = null
        var library: JSONObject? = null
        themes.mkdirs()
        logos.mkdirs()
        while (true) {
            val name = zip.next() ?: break
            val file = name.substringAfter('/')
            when {
                name == NOTE -> note = BackupNote.read(parseJson(zip.text()))
                name == LIBRARY -> library = parseJson(zip.text())
                name == PICTURE -> zip.pass(picture)
                name == "$THEMES/$file" && isName(file) -> zip.pass(File(themes, file))
                name == "$LOGOS/$file" && isName(file) -> zip.pass(File(logos, file))
                else -> zip.pass(null)
            }
        }
        if (note == null || library == null || library.optInt("version") !in 1..BackupNote.VERSION) throw IOException("Not a whole backup of this version")
        return Content(note, library)
    }

    /** Those that are still being written end with ".new". */
    private fun filesIn(folder: File) = folder.listFiles().orEmpty().filter { it.isFile && isName(it.name) && !it.name.endsWith(".new") }

    private fun isName(text: String) = text.length in 1..200 && text.none { it == '/' || it == '\\' || it.isISOControl() }

    /** Reads a ZIP that may be damaged or made to do harm: small files that grow without end, or names that lead elsewhere. */
    private class Bounded(input: InputStream) {
        private val zip = ZipInputStream(input.buffered())
        private val part = ByteArray(16_384)
        private var files = 0
        private var bytes = 0L

        /** The name of the next file, or null after the last. */
        fun next(): String? {
            val name = zip.nextEntry?.name ?: return null
            if (++files > MOST_FILES) throw IOException("Too many files")
            if (name.startsWith("/") || name.startsWith("\\") || ".." in name.split('/', '\\')) throw IOException("A file wants to go elsewhere: $name")
            return name
        }

        fun text(): String {
            val out = ByteArrayOutputStream()
            read(out, MOST_TEXT)
            return textOf(out.toByteArray())
        }

        /** Reads the file to its end, and into [to] if that is given. */
        fun pass(to: File?) {
            if (to == null) return read(null, MOST_BYTES)
            to.outputStream().use {
                read(it, MOST_BYTES)
                it.fd.sync() // The car may be switched off right after.
            }
        }

        private fun read(out: OutputStream?, limit: Int) {
            var size = 0
            var idle = 0
            while (true) {
                val n = zip.read(part)
                if (n < 0) return
                idle = if (n == 0) idle + 1 else 0
                if (idle > 100) throw EOFException("Cut off") // Android 4 gives 0 again and again instead of an error.
                size += n
                bytes += n
                if (size > limit || bytes > MOST_BYTES) throw IOException("Too large")
                out?.write(part, 0, n)
            }
        }
    }
}
