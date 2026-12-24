package me.ri3d.welle.screen

import android.Manifest
import me.ri3d.welle.R
import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place

/** The colours of the radio: how they follow the time of day, and the one of the main button. */
class LookPage(host: Host) : SettingsScreen(host, Page.LOOK, host.kit.text(R.string.look_title)) {
    private val prefs = app.prefs
    private val looks = app.looks
    private val theme = looks.theme
    private val times = LookTimes.of(theme).map { time ->
        val (day, night) = LookTimes.halves(time)
        time to ThemeCard(kit, kit.texts(R.array.look_times)[time.ordinal], "", looks.preview(day), looks.preview(night)).apply { onTap { choose(time) } }
    }

    /** Only for Horizon: a theme from a file brings its own colours for the main button. */
    private val accents = (if (theme.builtIn) Accent.entries else emptyList()).map { accent ->
        LookAccentRow(kit, accent, kit.texts(R.array.look_accents)[accent.ordinal]).apply { onTap { host.keepFocus { prefs.accent = accent } } }
    }
    private val onSetting: (String) -> Unit = { if (it == Prefs::daytime.name || it == Prefs::accent.name) mark() }

    init {
        columns(
            Column(kit, if (narrow) 1.6f else 2.6f, 480f).apply {
                heading(text(R.string.look_time))
                val across = if (theme.builtIn) 3 else 4
                val cards = themeCards(kit, times.map { it.second }) { if (it < 620) 2 else across }
                part(cards, high = cards::tall)
                if (!narrow) prose(text(R.string.look_sun), above = 20f, size = 20f, line = 27f)
            },
            Column(kit, 1f, 290f).apply {
                heading(text(R.string.look_main))
                for (row in accents) part(row, most = Column.MOST) { LookAccentRow.LEAST }
                if (accents.isEmpty()) prose(text(R.string.look_own_main, theme.name), above = 14f, size = 23f, line = 30f, color = Palette.PROSE)
                val change = Row(kit, text(R.string.look_theme), text(R.string.look_theme_note), Icon(kit, Glyph.CHEVRON, 30f, P.muted, 2.2f), 30f, 30f) {
                    host.go(Place.Themes())
                }
                part(change, if (accents.isEmpty()) 24f else 0f, Column.MOST, change::high)
                if (narrow) prose(text(R.string.look_sun), size = 20f, line = 27f)
            },
        )
    }

    private fun choose(time: Daytime) {
        host.keepFocus { prefs.daytime = time }
        // Without an answer, or with a no, the time zone tells roughly when the sun rises.
        if (time == Daytime.SUN) host.allow(Manifest.permission.ACCESS_COARSE_LOCATION) {}
    }

    private fun mark() {
        val chosen = LookTimes.shown(prefs.daytime, theme)
        for ((time, card) in times) card.chosen = time == chosen
        for (row in accents) row.chosen = row.accent == prefs.accent
    }

    override fun shown() {
        prefs.changes += onSetting
        mark()
    }

    override fun hidden() {
        prefs.changes -= onSetting
    }
}
