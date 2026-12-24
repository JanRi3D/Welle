package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Weight

/**
 * The backups one can restore, a line for each, and under them the line for a file from elsewhere.
 * The lines stay the same views when others are found, so that a knob does not lose its place.
 */
internal class BackupList(kit: Kit, private val pick: (index: Int) -> Unit, pickOther: () -> Unit) : Board(kit) {
    private val message = add(Label(kit, 23f, Weight.REGULAR, 30f, Palette.PROSE, maxLines = 6))
    private val found = ArrayList<Row>()
    private val other = line(kit.text(R.string.backup_other), kit.text(R.string.backup_other_note), pickOther)

    /** Shows the names and notes of backups, or a [message] when there are none. */
    fun show(backups: List<Pair<String, String>>, message: String) {
        while (found.size > backups.size) removeView(found.removeAt(found.lastIndex))
        backups.forEachIndexed { i, (name, note) ->
            if (i == found.size) found += line(name, note) { pick(i) }
            found[i].title = name
            found[i].hint = note
        }
        this.message.text = if (backups.isEmpty()) message else ""
        rearrange()
    }

    private fun line(title: String, note: String, tap: () -> Unit) =
        add(Row(kit, title, note, Icon(kit, Glyph.CHEVRON, 30f, Palette.SETTINGS.muted, 2.2f), 30f, 30f, tap))

    /** The height it needs if it is [width] wide. */
    fun high(width: Float) = messageHigh(width) + (found + other).sumOf { it.high(width).toDouble() }.toFloat()

    private fun messageHigh(width: Float) = if (found.isEmpty()) message.tall(width) + SPACE else 0f

    override fun arrange(w: Float, h: Float) {
        var y = messageHigh(w)
        message.at(0f, 0f, w, y)
        val spare = maxOf(0f, h - high(w)) / (found.size + 1)
        for (row in found + other) {
            val least = row.high(w)
            val high = maxOf(least, minOf(Column.MOST, least + spare))
            row.at(0f, y, w, high)
            y += high
        }
    }

    private companion object {
        const val SPACE = 14f
    }
}
