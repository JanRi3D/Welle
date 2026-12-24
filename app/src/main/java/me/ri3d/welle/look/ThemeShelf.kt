package me.ri3d.welle.look

import android.util.Log
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.parseJson
import me.ri3d.welle.data.readUpTo
import me.ri3d.welle.data.textOf
import java.io.File
import java.io.IOException

/** The themes the listener opened, each in a file of its own. A number in the file keeps their order. */
internal class ThemeShelf(private val folder: File) {
    class Opened(val theme: Theme, val place: Int)

    fun load(): List<Opened> =
        folder.listFiles().orEmpty().filter { it.name.endsWith(ENDING) }.mapNotNull(::open).sortedWith(compareBy({ it.place }, { it.theme.id }))

    fun save(opened: Opened) {
        try {
            folder.mkdirs()
            Library.replace(file(opened.theme), ThemeText.write(opened.theme, opened.place))
        } catch (e: IOException) {
            Log.w("Welle", "The theme ${opened.theme.id} was not saved: $e")
        }
    }

    fun remove(theme: Theme) {
        file(theme).delete()
    }

    private fun file(theme: Theme) = File(folder, theme.id + ENDING)

    private fun open(file: File): Opened? {
        val json = try {
            file.inputStream().use { it.readUpTo(ThemeText.LONGEST_FILE) }?.let { parseJson(textOf(it)) }
        } catch (e: IOException) {
            null
        }
        val id = file.name.removeSuffix(ENDING)
        val theme = (ThemeText.read(json, id) as? ThemeFile.Good)?.theme
        if (json == null || theme == null || id == Theme.HORIZON) {
            Log.w("Welle", "The theme file ${file.name} cannot be used")
            return null
        }
        return Opened(Theme(id, theme.name, theme.sets, theme.day, theme.night), json.optInt("place"))
    }

    private companion object {
        const val ENDING = ".json"
    }
}
