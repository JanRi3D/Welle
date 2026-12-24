package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.look.Palette
import me.ri3d.welle.look.Theme
import me.ri3d.welle.look.ThemeFile
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.allowFiles

/**
 * The themes: which one the radio has, its colours for the day and for the night, and new ones from files.
 *
 * New colours build the screen again at any time. The answer in a dialog and a file that was read
 * therefore go to the page that is [seen] then.
 */
class ThemesPage(host: Host) : SettingsScreen(host, Page.LOOK, host.kit.text(R.string.themes_title), { host.back() }) {
    private val looks = app.looks
    private val sheets = ThemeSheets(host)
    private val scroll get() = body.getChildAt(0) as Scroll

    init {
        val open = strongKey(text(R.string.themes_open), Glyph.OPEN, ::pick).apply { stroke = 2f }
        head(open, open.wide() + 60)
        build()
    }

    private fun build() {
        val theme = looks.theme
        body.removeAllViews()
        columns(choices(theme), actions(theme))
        if (scrolled > 0) scrollTo(scrolled)
    }

    private fun choices(theme: Theme) = Column(kit, if (narrow) 1.9f else 2.6f, 500f).apply {
        heading(text(R.string.themes_tap))
        val cards = themeCards(kit, looks.themes.map(::card)) { 3 }
        part(cards, high = cards::tall)
        if (theme.builtIn) {
            prose(text(R.string.themes_horizon), above = 24f, size = 23f, line = 30f, color = Palette.PROSE)
        } else {
            heading(text(R.string.themes_by_day), above = 10f)
            sets(theme, theme.day) { looks.choose(it, theme.night) }
            heading(text(R.string.themes_at_night), above = 12f)
            sets(theme, theme.night) { looks.choose(theme.day, it) }
        }
    }

    private fun card(theme: Theme): ThemeCard {
        val note = text(if (theme.builtIn) R.string.themes_built_in else R.string.themes_from_file)
        return ThemeCard(kit, theme.name, note, looks.preview(Daytime.DAY, theme), looks.preview(Daytime.NIGHT, theme)).apply {
            chosen = theme.id == looks.theme.id
            onTap { if (!chosen) change { looks.use(theme) } }
        }
    }

    private fun Column.sets(theme: Theme, current: Int, choose: (Int) -> Unit) {
        val keys = theme.sets.mapIndexed { i, set ->
            ThemeSetKey(kit, set).apply {
                chosen = i == current
                onTap { if (!chosen) change { choose(i) } }
            }
        }
        // Long names need wider buttons, unless the page is about as wide as that of the design.
        val isTight = narrow || host.width < kit.px(1700f) && theme.sets.any { it.name.length > 14 }
        val across = if (isTight) 2 else 4
        val rows = (keys.size + across - 1) / across
        val all = LookCards(kit, keys, 12f, { across }, { ThemeSetKey.LEAST })
        part(all, most = rows * ThemeSetKey.HIGH + (rows - 1) * 12, high = all::tall)
    }

    private fun actions(theme: Theme) = Column(kit, 1f, 260f).apply {
        name(theme)
        link(text(R.string.themes_see)) { host.radio() }
        lateinit var line: Row
        line = action(text(R.string.themes_save), text(R.string.themes_save_note), Glyph.SAVE) { save(theme, line) }
        if (!theme.builtIn) action(text(R.string.themes_remove), "", Glyph.BIN) { sheets.remove(theme) { change { looks.remove(theme) } } }
        about(R.string.themes_about, 22f)
        about(R.string.themes_way_back, 14f)
    }

    /** A touch smaller than in the design, so that the lines end where they end there. */
    private fun Column.about(id: Int, above: Float) = prose(text(id), above, size = 21.7f, line = 29f, color = Palette.PROSE)

    /** A heading that has room for a long name. */
    private fun Column.name(theme: Theme) {
        val name = Label(kit, 20f, Weight.SEMIBOLD, 26f, P.muted, maxLines = 2)
        name.text = theme.name
        part(name, above = 12f) { name.tall(it) + 8 }
    }

    private fun Column.action(title: String, note: String, icon: Glyph, tap: () -> Unit) =
        row(Row(kit, title, note, Icon(kit, icon, 30f, P.muted, 2.2f), 30f, 30f, tap))

    private fun save(theme: Theme, line: Row) = host.allowFiles { granted ->
        if (!granted) return@allowFiles host.say(text(R.string.app_no_files))
        looks.save(theme) { name ->
            val saved = if (name == null) text(R.string.app_not_saved) else text(R.string.themes_saved, name)
            // The page may have been built again, or left, before the file was written.
            if (name != null && line.isShown) line.apply { hint = saved }.refit() else host.say(saved)
        }
    }

    private fun pick(): Unit = host.pickFile(listOf("json")) { file ->
        looks.read(file) { result ->
            when (result) {
                is ThemeFile.Good -> seen?.run { sheets.use(result.theme) { change { looks.add(result.theme) } } }
                ThemeFile.HardToRead -> seen?.run { sheets.refuse(::pick) }
                ThemeFile.NoTheme -> host.say(text(R.string.themes_no_theme))
            }
        }
    }

    /** A page that was only just built has to be laid out before it can be scrolled. */
    private fun scrollTo(y: Int) = scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(view: View, l: Int, t: Int, r: Int, b: Int, oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
            view.removeOnLayoutChangeListener(this)
            view.scrollTo(0, y)
        }
    })

    override fun shown() {
        seen = this
    }

    override fun hidden() {
        if (seen === this) seen = null
    }

    private companion object {
        /** The page as long as one can see it. */
        var seen: ThemesPage? = null

        /** Where the page was scrolled to when a change builds it again, or 0. */
        var scrolled = 0

        /** Changes something about the themes and shows it. If the colours of the radio stay as they are, the page has to see to that itself. */
        fun change(what: () -> Unit) {
            val page = seen ?: return what()
            scrolled = page.scroll.scrollY
            page.host.keepFocus {
                what()
                if (seen === page) page.build()
            }
            scrolled = 0
        }
    }
}
