package me.ri3d.welle.logo

import me.ri3d.welle.net.replaceBy
import java.io.File
import java.io.IOException

/**
 * The files of the logos, a PNG for each station. Their names tell the station, and how the logo came here. Any thread
 * may read; only one at a time may write.
 */
internal class LogoFolder(private val folder: File) {
    enum class Origin(val ending: String) {
        /** The listener chose it. */
        CHOSEN(".own.png"),

        /** Welle found it, and may replace it by a newer one. */
        FOUND(".png"),

        /** The listener took it away, so this is only a sign to leave it at that. */
        REFUSED(".none"),
    }

    /** How the logo of each station came here, by [key]. */
    fun list(): Map<String, Origin> {
        val found = HashMap<String, Origin>()
        for (name in folder.list().orEmpty()) {
            val origin = Origin.values().find { name.endsWith(it.ending) } ?: continue
            val key = name.removeSuffix(origin.ending)
            val other = found[key]
            if (other == null || origin < other) found[key] = origin
        }
        return found
    }

    /** The logo of a station, or null if it has none. */
    fun find(id: String): File? = listOf(Origin.CHOSEN, Origin.FOUND).map { file(id, it) }.find { it.isFile }

    fun isChosen(id: String): Boolean = file(id, Origin.CHOSEN).isFile

    /** Either the old or the new logo is there, never half of one. */
    @Throws(IOException::class)
    fun write(id: String, origin: Origin, png: ByteArray) {
        folder.mkdirs()
        val file = file(id, origin)
        val draft = File(file.path + DRAFT)
        try {
            draft.outputStream().use {
                it.write(png)
                it.fd.sync()
            }
            if (!file.replaceBy(draft)) throw IOException("Cannot write $file")
        } finally {
            draft.delete()
        }
        for (other in Origin.values()) if (other != origin) file(id, other).delete()
        missing(id).delete()
    }

    /** Writes down that the icon of a web station, which has this [address], is of no use. */
    @Throws(IOException::class)
    fun miss(id: String, address: String, now: Long) {
        folder.mkdirs()
        val file = missing(id)
        file.writeText(address)
        file.setLastModified(now)
    }

    /** Whether it is too early to ask for that icon again. */
    fun isMissing(id: String, address: String, now: Long): Boolean = try {
        val file = missing(id)
        file.isFile && now - file.lastModified() in 0..WEEK && file.readText() == address
    } catch (e: IOException) {
        false
    }

    /** Takes the logo of a station away for good. */
    @Throws(IOException::class)
    fun refuse(id: String) {
        // These first: on a full disk it is more important that they go than that the sign can be written.
        file(id, Origin.CHOSEN).delete()
        file(id, Origin.FOUND).delete()
        write(id, Origin.REFUSED, ByteArray(0))
    }

    /** Throws away the logos of stations that have been gone for two months. [keys] are those of the ones that are here. */
    fun sweep(keys: Set<String>, now: Long) {
        for (file in folder.listFiles().orEmpty()) {
            val age = now - file.lastModified()
            val origin = Origin.values().find { file.name.endsWith(it.ending) }
            when {
                origin == null -> if (file.name.endsWith(DRAFT) || file.name.endsWith(MISSING) && age !in 0..WEEK) file.delete()
                // The time of the file tells when its station was last seen here. One from the future comes from a wrong clock.
                age < 0 || file.name.removeSuffix(origin.ending) in keys -> if (age !in 0..WEEK) file.setLastModified(now)
                age > KEPT -> file.delete()
            }
        }
    }

    private fun file(id: String, origin: Origin) = File(folder, key(id) + origin.ending)
    private fun missing(id: String) = File(folder, key(id) + MISSING)

    companion object {
        private const val DRAFT = ".new"
        private const val MISSING = ".missing"
        private const val WEEK = 7 * 86_400_000L
        private const val KEPT = 60 * 86_400_000L

        /** "dab-d210" for "dab:d210", and nothing that could lead out of the folder. */
        fun key(id: String): String = id.map { if (it.isLetterOrDigit()) it else '-' }.joinToString("")
    }
}
