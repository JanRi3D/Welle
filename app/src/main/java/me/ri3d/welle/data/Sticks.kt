package me.ri3d.welle.data

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.IOException

/** The USB sticks and memory cards that are plugged in. */
internal class Sticks(context: Context) {
    private val context = context.applicationContext

    /** The top folder of each, for looking around. From Android 11 on these are closed to apps. */
    val roots: List<File>
        get() = if (Build.VERSION.SDK_INT >= 30) emptyList() else {
            val inside = path(Environment.getExternalStorageDirectory())
            // Real sticks come before cards, which may be built in.
            (known() + mounted()).distinct().sortedByDescending { it.contains("usb", true) || it.contains("udisk", true) }.map(::File)
                .filter { it.isDirectory && it.canRead() && path(it) != inside && !path(it).startsWith("/storage/emulated") }
                .distinctBy(::path)
        }

    /** Folders on them in which Welle can write: one at the top, or the one that Android gives to the app. */
    val shelves: List<File> get() = roots.filter { it.canWrite() }.map { File(it, "Welle") } + own

    /** The folders that Android gives to the app on each of them. */
    val own: List<File>
        get() = if (Build.VERSION.SDK_INT < 19) emptyList() else context.getExternalFilesDirs(null).orEmpty().drop(1).filter { it != null && it.canWrite() }

    /** Those that Android knows. It has no open way to ask before version 7. */
    private fun known(): List<String> = try {
        val manager = context.getSystemService(Context.STORAGE_SERVICE)
        val state = manager.javaClass.getMethod("getVolumeState", String::class.java)
        val paths = manager.javaClass.getMethod("getVolumePaths").invoke(manager) as Array<*>
        paths.filterIsInstance<String>().filter { state.invoke(manager, it) == Environment.MEDIA_MOUNTED }
    } catch (e: Exception) {
        emptyList()
    }

    private fun mounted(): List<String> = try {
        File("/proc/mounts").useLines { sticksAmong(it) }
    } catch (e: IOException) {
        emptyList()
    }

    private fun path(file: File): String = try {
        file.canonicalPath
    } catch (e: IOException) {
        file.absolutePath
    }
}

private val STICK = Regex(
    "/(mnt|storage)/((usb|udisk|ext_?sd|external_?s|sdcard[1-9]|[0-9a-f]{4}-[0-9a-f]{4})[^/]*|sd[a-z][0-9]*)(/[^/]+){0,2}",
    RegexOption.IGNORE_CASE,
)

/** Finds sticks and cards in the kernel's list of drives. Car radios like to mount them without telling Android. */
internal fun sticksAmong(mounts: Sequence<String>): List<String> =
    mounts.map { it.split(' ') }.filter { it.size > 2 && it[2] != "tmpfs" }.map { it[1].replace("\\040", " ") }.filter(STICK::matches).toList()
