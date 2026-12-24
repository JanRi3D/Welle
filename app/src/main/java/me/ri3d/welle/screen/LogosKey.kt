package me.ri3d.welle.screen

import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Key

/** The large button of the pages for logos and backups: light, with an arrow, to start something, and dark while that runs. */
internal fun Key.showLarge(text: String, runs: Boolean) {
    val colors = Palette.SETTINGS
    plate(if (runs) colors.ground else colors.fg, if (runs) colors.edge else 0, 22f)
    ink = if (runs) colors.fg else colors.ground
    icon = if (runs) null else Glyph.SAVE
    iconSize = 38f
    stroke = 2f
    gap = 16f
    textSize = 32f
    this.text = text
}
