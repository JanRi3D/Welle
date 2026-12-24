package me.ri3d.welle.data

import java.io.File
import java.io.IOException

/**
 * Exchanges a file or folder for another one that was prepared beside it. The old one waits until
 * [finish]. If the process is killed before that, [undo] brings it back at the next start.
 */
internal class Swap(private val place: File) {
    /** The other one is prepared here. If there is nothing when [take] comes, nothing will be in the place. */
    val fresh = File(place.path + ".new")

    /** What was in the place. An empty file stands for nothing. */
    private val old = File(place.path + ".old")
    private val waste = File(place.path + ".gone")

    @Throws(IOException::class)
    fun take() {
        val moved = if (place.exists()) place.renameTo(old) else old.createNewFile()
        if (!moved) throw IOException("$place cannot be moved")
        if (fresh.exists() && !fresh.renameTo(place)) throw IOException("$fresh cannot be moved")
    }

    /** Takes back what [take] did, if it did anything. */
    fun undo() {
        if (old.exists()) {
            place.deleteRecursively()
            if (old.isFile && old.length() == 0L) old.delete() else old.renameTo(place)
        }
        clean()
    }

    /** The other one stays. This is quick, the rest is up to [clean]. */
    fun finish() {
        if (!old.renameTo(waste)) old.deleteRecursively()
    }

    fun clean() {
        fresh.deleteRecursively()
        waste.deleteRecursively()
    }
}
