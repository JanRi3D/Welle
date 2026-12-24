package me.ri3d.welle.data

/** A backup that was found. */
data class Backup(val file: PickedFile, val at: Long, val stations: Int, val presets: Int, val onUsb: Boolean)

/** Saves stations, presets, songs, logos, themes and settings in one file, and brings them back. For the main thread. */
interface Backups {
    /** Those on the device and on a USB stick, the newest first. Empty until [look] found them. */
    val found: List<Backup>
    val changes: Changes<List<Backup>>

    /** Looks for backups in the background. */
    fun look()

    fun save(toUsb: Boolean, done: (ok: Boolean) -> Unit)

    /** Reads what is in a file, or gives null if it is no backup of Welle. */
    fun check(file: PickedFile, done: (Backup?) -> Unit)

    /** Replaces everything by what is in the backup. */
    fun restore(backup: Backup, done: (ok: Boolean) -> Unit)
}
