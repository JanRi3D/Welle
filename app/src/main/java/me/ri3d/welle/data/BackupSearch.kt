package me.ri3d.welle.data

import android.content.Context
import android.os.Build
import java.io.File

/** Looks for backups where Welle puts them and where people do: in the shared folders of the device and on sticks. */
internal class BackupSearch(context: Context) : () -> List<BackupSearch.Found> {
    class Found(val file: PickedFile, val changed: Long, val onUsb: Boolean)

    private val context = context.applicationContext
    private val sticks = Sticks(context)

    /** The newest first. Going by the name, some may turn out to be something else. */
    override fun invoke(): List<Found> {
        val onDevice = if (Build.VERSION.SDK_INT >= 29) {
            MediaShelf(context).find("%$MARK%$ENDING").map { Found(it.file, it.changed, onUsb = false) }
        } else {
            listOfNotNull(SharedStorage.shared(Folder.DOCUMENTS), SharedStorage.shared(Folder.DOWNLOAD)).flatMap { inside(it, onUsb = false) }
        }
        val folders = sticks.roots.flatMap { root -> listOf(root, File(root, "Welle"), File(root, "Documents/Welle"), File(root, "Download")) }
        val onSticks = (folders + sticks.own).flatMap { inside(it, onUsb = true) }
        return (onDevice + onSticks).sortedByDescending { it.changed }
    }

    private fun inside(folder: File, onUsb: Boolean) = folder.listFiles().orEmpty()
        .filter { it.isFile && it.name.contains(MARK, ignoreCase = true) && it.name.endsWith(ENDING, ignoreCase = true) }
        .map { Found(LocalFile(it, onUsb), it.lastModified(), onUsb) }

    private companion object {
        const val MARK = "welle-backup"
        const val ENDING = ".zip"
    }
}
