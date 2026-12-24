package me.ri3d.welle.screen

import android.graphics.Canvas
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.GlyphPen
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** A card of the file browser: a file, a folder, or the way up. */
class FilesScreenCard(kit: Kit, private val p: Palette) : Tap(kit) {
    class Entry(val icon: Glyph, val name: String, val tap: () -> Unit)

    private val pen = GlyphPen(kit)
    private val name = add(Label(kit, 28f, Weight.SEMIBOLD, 34f, p.fg, maxLines = 2, middle = true, least = 22f))
    private var icon = Glyph.FILE

    init {
        plate(p.ground, 0, 22f)
        arranged { w, h -> name.at(PAD + ICON + 24, 0f, w - 2 * PAD - ICON - 24, h) }
    }

    fun show(entry: Entry) {
        icon = entry.icon
        name.text = entry.name
        contentDescription = entry.name
        onTap(entry.tap)
        invalidate()
    }

    override fun drawContent(canvas: Canvas) =
        pen.draw(canvas, icon, kit.px(PAD), (height - kit.px(ICON)) / 2, ICON, p.fg, if (icon == Glyph.ARROW_UP) 1.8f else 1.6f)

    private companion object {
        const val PAD = 28f
        const val ICON = 40f
    }
}
