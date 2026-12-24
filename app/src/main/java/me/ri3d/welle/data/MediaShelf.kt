package me.ri3d.welle.data

import android.annotation.TargetApi
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import android.webkit.MimeTypeMap
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/** The shared folders from Android 10 on, where apps get at them through the media store only. It needs no permission. */
@TargetApi(29)
internal class MediaShelf(context: Context) {
    class Found(val file: SharedFile, val changed: Long)

    private val resolver = context.applicationContext.contentResolver
    private val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Writes a file and gives the name it got. Nobody sees it before it is complete. */
    @Throws(IOException::class)
    fun save(folder: String, name: String, write: (OutputStream) -> Unit): String {
        val row = ContentValues()
        row.put(MediaColumns.RELATIVE_PATH, folder)
        row.put(MediaColumns.DISPLAY_NAME, name)
        // The media store changes the ending of a name if it is not the one it knows for the type.
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        row.put(MediaColumns.MIME_TYPE, type ?: "application/octet-stream")
        row.put(MediaColumns.IS_PENDING, 1)
        val address = resolver.insert(files, row) ?: throw IOException("The media store takes no $name")
        var complete = false
        try {
            val file = resolver.openFileDescriptor(address, "w") ?: throw IOException("$address cannot be opened")
            file.use {
                val buffer = BufferedOutputStream(FileOutputStream(it.fileDescriptor), 65_536)
                write(buffer)
                buffer.flush()
                it.fileDescriptor.sync()
            }
            complete = resolver.update(address, ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }, null, null) > 0
            if (!complete) throw IOException("The media store does not show $address")
        } finally {
            if (!complete) resolver.delete(address, null, null)
        }
        return nameOf(address) ?: name
    }

    private fun nameOf(address: Uri): String? =
        resolver.query(address, arrayOf(MediaColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }

    /** The files whose names are like a pattern of SQL, the newest first. Those of other apps stay hidden. */
    fun find(pattern: String): List<Found> {
        val columns = arrayOf(MediaColumns._ID, MediaColumns.DISPLAY_NAME, MediaColumns.DATE_MODIFIED)
        val found = ArrayList<Found>()
        resolver.query(files, columns, "${MediaColumns.DISPLAY_NAME} LIKE ?", arrayOf(pattern), "${MediaColumns.DATE_MODIFIED} DESC")?.use {
            while (it.moveToNext()) {
                val address = ContentUris.withAppendedId(files, it.getLong(0))
                found += Found(SharedFile(resolver, address, it.getString(1)), it.getLong(2) * 1000)
            }
        }
        return found
    }
}
