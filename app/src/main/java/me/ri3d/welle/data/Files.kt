package me.ri3d.welle.data

import java.io.InputStream
import java.io.OutputStream

/** A file the listener chose, wherever it lies. */
interface PickedFile {
    val name: String

    /** Not on the main thread: the file may be on a slow stick or in the cloud. */
    fun open(): InputStream
}

enum class Folder { DOCUMENTS, DOWNLOAD, USB }

/** Places where files stay when Welle is removed, and where other apps see them. */
interface Storage {
    /** A USB stick or memory card is there and can be written to. */
    val hasUsb: Boolean

    /**
     * Writes a file in the background. [done] is called on the main thread with the name the file got
     * ("logos-2.zip" if there was one already), or null if it could not be written.
     */
    fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit)
}
