package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.look.Theme
import me.ri3d.welle.look.ThemeSet
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Weight

/** The questions about themes. */
internal class ThemeSheets(private val host: Host) {
    private val kit = host.kit

    /** Shows what is in a theme file and asks whether the radio should look like that. */
    fun use(theme: Theme, take: () -> Unit) {
        val contents = ThemeContents(kit, theme)
        ask(
            Sheet(kit, 1320f).title(text(R.string.themes_use, theme.name)).part(contents, 14f, contents::high),
            answer(R.string.themes_use_key, Sheet.Style.STRONG, take),
            answer(R.string.themes_not_now, Sheet.Style.PLAIN),
        )
    }

    fun refuse(again: () -> Unit) = ask(
        Sheet(kit).title(text(R.string.themes_hard_to_read)).prose(text(R.string.themes_hard_to_read_text)),
        answer(R.string.themes_another, Sheet.Style.STRONG, again),
        answer(R.string.app_close, Sheet.Style.PLAIN),
    )

    fun remove(theme: Theme, away: () -> Unit) = ask(
        Sheet(kit).title(text(R.string.themes_remove_title, theme.name)).prose(text(R.string.themes_remove_text)),
        answer(R.string.app_remove, Sheet.Style.DANGER, away),
        answer(R.string.themes_keep, Sheet.Style.PLAIN),
    )

    private fun ask(sheet: Sheet, vararg answers: Triple<String, Sheet.Style, () -> Unit>) = host.show(sheet.buttons(*answers, above = 26f))

    private fun answer(name: Int, style: Sheet.Style, action: () -> Unit = {}) = Triple(text(name), style) {
        host.hideSheet()
        action()
    }

    private fun text(id: Int, vararg args: Any) = kit.text(id, *args)
}

/** What is in a theme: the radio in its colours on the left, all sets on the right. */
private class ThemeContents(kit: Kit, theme: Theme) : Board(kit) {
    private val preview = add(ThemePreview(kit, theme.sets[theme.day].palette, theme.sets[theme.night].palette))
    private val checked = add(prose(kit.text(R.string.themes_checked)))
    private val choice = add(prose(kit.text(if (theme.sets.size > 1) R.string.themes_choice else R.string.themes_no_choice)))
    private val sets = theme.sets.map { add(SetName(kit, it)) }

    private fun prose(text: String) = Label(kit, 23f, Weight.REGULAR, 30f, Palette.PROSE, maxLines = 4).also { it.text = text }

    fun high(width: Float): Float {
        val beside = beside(width)
        return maxOf(ThemePreview.high(previewWide(width)), setsTop(beside) + ThemeFlow.high(places(beside)))
    }

    private fun previewWide(width: Float) = width * 580 / 1236
    private fun beside(width: Float) = width - previewWide(width) - 40
    private fun setsTop(beside: Float) = checked.tall(beside) + 14 + choice.tall(beside) + 22
    private fun places(beside: Float) = ThemeFlow.places(sets.map { it.wide() }, beside, 40f)

    override fun arrange(w: Float, h: Float) {
        val wide = previewWide(w)
        preview.at(0f, 0f, wide, ThemePreview.high(wide))
        val beside = beside(w)
        val x = wide + 40
        checked.at(x, 0f, beside, checked.tall(beside))
        choice.at(x, checked.tall(beside) + 14, beside, choice.tall(beside))
        val top = setsTop(beside)
        places(beside).forEachIndexed { i, place -> sets[i].at(x + place.x, top + place.y, place.w, place.h) }
    }
}

/** The disc of a set and its name next to it. */
private class SetName(kit: Kit, set: ThemeSet) : Board(kit) {
    private val disc = add(ThemeDisc(kit, set.palette))
    private val name = add(Label(kit, 23f, Weight.SEMIBOLD, 28f, Palette.SETTINGS.fg, middle = true, least = 16f)).also { it.text = set.name }

    /** With the disc, the space after it, and a little more for the rounding on small displays. */
    fun wide() = 40 + 12 + name.wide() + 2

    override fun arrange(w: Float, h: Float) {
        disc.at(0f, 0f, h, h)
        name.at(h + 12, 0f, w - h - 12, h)
    }
}

/** Puts things of different widths next to each other, and into the next line when there is no more room. */
internal object ThemeFlow {
    private const val GAP = 24f
    private const val BETWEEN = 14f

    /** The places for things of these [widths]. At least two fit in a line, of more than eight at least three, so that all of them stay in sight. */
    fun places(widths: List<Float>, width: Float, high: Float): List<Area> {
        val across = if (widths.size > 8) 3 else 2
        val most = (width - (across - 1) * GAP) / across
        var x = 0f
        var y = 0f
        return widths.map { wanted ->
            val wide = minOf(wanted, most)
            if (x > 0 && x + wide > width + .01f) {
                x = 0f
                y += high + BETWEEN
            }
            Area(x, y, wide, high).also { x += wide + GAP }
        }
    }

    fun high(places: List<Area>): Float = places.maxOf { it.bottom }
}
