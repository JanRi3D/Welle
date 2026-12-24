package me.ri3d.welle.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backups as ZIP files in Documents/Welle or on a stick, see [BackupZip].
 *
 * The folders of the themes and logos and the listener's own picture are exchanged as a whole. When
 * that happened, [restored] tells their owners to read them again.
 */
class FileBackups internal constructor(
    private val library: Library,
    private val prefs: Prefs,
    private val themes: File,
    private val logos: File,
    private val picture: File,
    private val storage: Storage,
    private val loop: Loop,
    private val now: () -> Long,
    private val search: () -> List<BackupSearch.Found>,
    private val work: (() -> Unit) -> Unit,
) : Backups {
    constructor(
        context: Context, library: Library, prefs: Prefs, looksFolder: File, logosFolder: File, pictureFile: File,
        storage: Storage, loop: Loop, now: () -> Long,
    ) : this(library, prefs, looksFolder, logosFolder, pictureFile, storage, loop, now, BackupSearch(context), errands("backups"))

    override var found: List<Backup> = emptyList()
        private set
    override val changes = Changes<List<Backup>>()

    /** Tells that themes, logos and the own picture on disk are those of a backup. Stations and settings follow right after. */
    val restored = Changes<Backup>()

    private val themeSwap = Swap(themes)
    private val logoSwap = Swap(logos)
    private val pictureSwap = Swap(picture)
    private val swaps = listOf(themeSwap, logoSwap, pictureSwap)

    /** A backup is being saved or restored. Only one at a time, or old and new files would get mixed. */
    private var busy = false

    init {
        swaps.forEach { it.undo() }
    }

    override fun look() = work {
        val files = try {
            search()
        } catch (e: RuntimeException) { // The media store may be busy or broken.
            Log.w("Welle", "Cannot look for backups: $e")
            emptyList()
        }
        val list = files.take(MOST_READ).mapNotNull { found -> read(found.file)?.copy(onUsb = found.onUsb) }
            .distinctBy { Triple(it.file.name, it.at, it.onUsb) } // A stick can be there under two paths.
            .sortedByDescending { it.at }.take(MOST_SHOWN)
        loop.post {
            found = list
            changes.tell(list)
        }
    }

    override fun save(toUsb: Boolean, done: (ok: Boolean) -> Unit) = whenFree {
        val at = now()
        val note = BackupNote(at, library.stations.size, library.presets.count { it != null }, prefs.all() - OF_THIS_DEVICE)
        val stations = library.write()
        val name = "welle-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(at)) + ".zip"
        storage.save(if (toUsb) Folder.USB else Folder.DOCUMENTS, name, "application/zip", { BackupZip.write(it, note, stations, themes, logos, picture) }) { saved ->
            busy = false
            if (saved != null) {
                prefs.lastBackup = at.toString()
                look()
            }
            done(saved != null)
        }
    }

    override fun check(file: PickedFile, done: (Backup?) -> Unit) = work {
        val backup = read(file)
        loop.post { done(backup) }
    }

    override fun restore(backup: Backup, done: (ok: Boolean) -> Unit) = whenFree {
        work {
            val content = try {
                exchange(backup.file)
            } catch (e: Exception) { // Also what the app that has the file throws.
                Log.w("Welle", "The backup was not restored: $e")
                null
            }
            loop.post {
                if (content != null) {
                    restored.tell(backup)
                    library.read(content.library)
                    prefs.replaceAll(content.note.settings - OF_THIS_DEVICE + prefs.all().filterKeys { it in OF_THIS_DEVICE })
                    prefs.ownPicture++ // It may be another one.
                    swaps.forEach { it.finish() }
                }
                busy = false
                done(content != null)
                work { swaps.forEach { it.clean() } }
            }
        }
    }

    private fun whenFree(start: () -> Unit) {
        if (busy) {
            loop.later(200) { whenFree(start) }
        } else {
            busy = true
            start()
        }
    }

    private fun read(file: PickedFile): Backup? = try {
        file.open().use(BackupZip::note)?.let { Backup(file, it.at, it.stations, it.presets, (file as? LocalFile)?.onUsb == true) }
    } catch (e: Exception) {
        null
    }

    /** Puts the files of a backup in place, but only once all of it has been read and nothing is wrong with it. */
    private fun exchange(file: PickedFile): BackupZip.Content {
        try {
            swaps.forEach { it.clean() }
            val content = file.open().use { BackupZip.unpack(it, themeSwap.fresh, logoSwap.fresh, pictureSwap.fresh) }
            val stations = Library(null).apply { read(content.library) }.stations // Throws if it cannot take something in it.
            if (!stations.all { PLAIN_ID.matches(it.id) }) throw IOException("A station has a strange id") // Logos are files with such names.
            swaps.forEach { it.take() }
            return content
        } catch (e: Exception) {
            swaps.forEach { it.undo() }
            throw e
        }
    }

    private companion object {
        const val MOST_SHOWN = 20

        /** Some of them may turn out to be something else. */
        const val MOST_READ = 40

        val PLAIN_ID = Regex("[A-Za-z0-9:_-]+")

        /** What a backup neither holds nor changes. */
        val OF_THIS_DEVICE = setOf(Prefs::lastBackup.name, Prefs::paused.name, Prefs::ownPicture.name, Prefs::heardLately.name)
    }
}
