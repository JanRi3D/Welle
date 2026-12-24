package me.ri3d.welle.data

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.OutputStream

/**
 * The Documents and Download folders of the device, and the sticks in it.
 *
 * Android 6 to 9 want the listener to allow WRITE_EXTERNAL_STORAGE first; without it nothing can be saved.
 */
class SharedStorage(context: Context, private val loop: Loop) : Storage {
    private val context = context.applicationContext
    private val sticks = Sticks(context)
    private val work = errands("files")

    override val hasUsb get() = sticks.shelves.isNotEmpty()

    override fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit) = work {
        val saved = try {
            if (folder != Folder.USB && Build.VERSION.SDK_INT >= 29) {
                MediaShelf(context).save(if (folder == Folder.DOCUMENTS) "Documents/Welle/" else "Download/", name, write)
            } else {
                val file = writeNew(if (folder == Folder.USB) sticks.shelves else listOfNotNull(shared(folder)), name, write)
                // Only then do computers and other apps see it.
                MediaScannerConnection.scanFile(context, arrayOf(file.path), arrayOf(type), null)
                file.name
            }
        } catch (e: Exception) {
            Log.w("Welle", "$name was not saved: $e")
            null
        }
        loop.post { done(saved) }
    }

    internal companion object {
        /** Where a folder of the device is before Android 10, or null while its storage is away. */
        fun shared(folder: Folder): File? = when {
            Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED -> null
            // Environment.DIRECTORY_DOCUMENTS is younger than some devices, the folder is not.
            folder == Folder.DOCUMENTS -> File(Environment.getExternalStoragePublicDirectory("Documents"), "Welle")
            else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }
    }
}
