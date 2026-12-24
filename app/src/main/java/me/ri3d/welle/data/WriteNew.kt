package me.ri3d.welle.data

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** The hidden name of a file while it is written. One that a killed process left behind is written over the next time. */
private const val DRAFT = ".welle.part"

/**
 * Writes a file into the first of some folders that takes one. The file gets its name when it is
 * complete, so there is never half of one, and it never takes the place of another: a name that
 * exists gets a number.
 */
@Throws(IOException::class)
internal fun writeNew(folders: List<File>, name: String, write: (OutputStream) -> Unit): File {
    for (folder in folders) {
        val draft = File(folder, DRAFT)
        val stream = try {
            folder.mkdirs()
            FileOutputStream(draft)
        } catch (e: IOException) {
            continue
        }
        try {
            stream.use {
                val buffer = BufferedOutputStream(it, 65_536)
                write(buffer)
                buffer.flush()
                it.fd.sync()
            }
            val file = free(folder, name)
            if (!draft.renameTo(file)) throw IOException("$draft cannot be renamed")
            return file
        } finally {
            draft.delete()
        }
    }
    throw IOException(if (folders.isEmpty()) "There is no storage for it" else "Nothing can be written to $folders")
}

private fun free(folder: File, name: String): File {
    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
    var file = File(folder, name)
    var number = 1
    while (file.exists()) file = File(folder, "${name.substring(0, dot)}-${++number}${name.substring(dot)}")
    return file
}
