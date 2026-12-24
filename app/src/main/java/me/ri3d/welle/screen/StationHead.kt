package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.key
import me.ri3d.welle.ui.strongKey

/** What stands above a group: the search or a sentence, the buttons that belong to the group, and always Home. */
class StationHead(
    kit: Kit, private val p: Palette, private val roomy: Boolean, typed: (String) -> Unit,
    scan: () -> Unit, web: () -> Unit, order: () -> Unit, done: () -> Unit, save: () -> Unit, home: () -> Unit,
) : Board(kit) {
    val search = add(StationSearch(kit, p, typed))
    private val sentence = add(Label(kit, 31f, Weight.MEDIUM, 40f, p.fg, maxLines = 2, middle = true, least = 22f))
    private val scan = iconKey(Glyph.SCAN, R.string.stations_scan, scan).apply { iconSize = 34f }
    private val web = iconKey(Glyph.GLOBE, R.string.stations_find_web, web)
    private val order = iconKey(Glyph.SLIDERS, R.string.radio_order, order)
    private val save = iconKey(Glyph.SAVE, R.string.stations_save_list, save)
    private val done = add(kit.strongKey(p, 22f, done)).apply {
        text = kit.text(R.string.app_done)
        textSize = 30f
    }
    private val home = iconKey(Glyph.HOME, R.string.radio_home, home)

    /** On narrow screens the words stand under the icons. */
    private fun iconKey(glyph: Glyph, name: Int, tap: () -> Unit) = add(kit.key(p, 22f, tap)).apply {
        icon = glyph
        iconSize = if (roomy) 36f else 34f
        text = kit.text(name)
        textSize = if (roomy) 28f else 21f
        gap = if (roomy) 18f else 6f
        stacked = !roomy
    }

    fun forStations() = show(null, scan, web)

    fun forPresets(ordering: Boolean) = if (ordering) show(R.string.stations_order_hint, done) else show(null, order)

    /** [any]: there are songs. [saved]: and they are in a file. */
    fun forSongs(any: Boolean, saved: Boolean) {
        save.text = kit.text(if (saved) R.string.stations_saved else R.string.stations_save_list)
        save.icon = if (saved) Glyph.CHECK else Glyph.SAVE
        show(R.string.stations_songs_hint, if (any) save else null)
    }

    /** Without [words] there is the search. */
    private fun show(words: Int?, vararg keys: Key?) {
        search.visibility = if (words == null) View.VISIBLE else View.GONE
        sentence.visibility = if (words == null) View.GONE else View.VISIBLE
        sentence.text = words?.let { kit.text(it) }.orEmpty()
        val (coming, going) = listOf(scan, web, order, save, done).partition { it in keys }
        for (key in coming) key.visibility = View.VISIBLE
        // A knob on a button that goes away stands on the one that comes instead.
        if (going.any { it.isFocused }) coming.firstOrNull()?.requestFocus()
        for (key in going) key.visibility = View.GONE
        rearrange()
    }

    override fun arrange(w: Float, h: Float) {
        var right = w
        for (key in listOf(home, done, save, order, web, scan)) if (key.visibility == View.VISIBLE) {
            val wide = wide(key)
            key.at(right - wide, 0f, wide, h)
            right -= wide + 12
        }
        search.at(0f, 0f, right, h)
        sentence.at(0f, 0f, right, h)
    }

    private fun wide(key: Key) = when {
        key === done -> key.wide() + if (roomy) 140 else 84
        !roomy -> maxOf(100f, key.wide() + 28)
        key === home -> 181f
        else -> key.wide() + 72
    }
}
