package me.ri3d.welle.demo

import me.ri3d.welle.R
import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.look.Theme
import me.ri3d.welle.look.ThemeSet
import me.ri3d.welle.screen.ThemeSheets
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place

/** The settings for how the radio looks: pictures, colours and themes. */
val lookBoards: Boards = mapOf(
    "Picture" to { picture(null) },
    "Look" to { follow(); Shot(Place.Settings(Page.LOOK)) },
    "Themes" to { themes(CLASSIC) },
    "ThemeOpen" to { val opened = theme(NIGHT_FLIGHT); themes(Theme.HORIZON) { host -> ThemeSheets(host).use(opened) {} } },
    "ThemeBad" to { themes(Theme.HORIZON) { host -> ThemeSheets(host).refuse {} } },

    // What the design has no picture of.
    "PictureOwn" to { picture(1) },
    "PictureOwnChosen" to { prefs.backdrop = Backdrop.OWN; picture(4) },
    "LookFile" to { looks.use(theme(CLASSIC)); Shot(Place.Settings(Page.LOOK)) },
    "ThemesHorizon" to { themes(Theme.HORIZON) },
    "ThemesMany" to { many(); Shot(Place.Settings(Page.LOOK), Place.Themes()) },
    "ThemeOpenMany" to { themes(Theme.HORIZON) { host -> ThemeSheets(host).use(long(8)) {} } },
    "ThemeOpenOne" to { themes(Theme.HORIZON) { host -> ThemeSheets(host).use(long(1)) {} } },
    "ThemeRemove" to { themes(CLASSIC) { host -> press(host, host.kit.text(R.string.themes_remove)) } },

    // What happens after a tap.
    "PictureTapped" to { picture(1) { host -> press(host, host.kit.texts(R.array.picture_backdrops)[Backdrop.OWN.ordinal]) } },
    "LookTapped" to { follow(); tapped(Page.LOOK) { listOf(texts(R.array.look_accents)[1], texts(R.array.look_times)[5]) } },
    "LookToThemes" to { tapped(Page.LOOK) { listOf(text(R.string.look_theme) + ". " + text(R.string.look_theme_note)) } },
    "ThemesTapped" to {
        themes(Theme.HORIZON) { host ->
            press(host, "Classic Dials. " + host.kit.text(R.string.themes_from_file))
            press(host, "Racing green")
        }
    },
    "ThemesRemoved" to {
        themes(CLASSIC) { host ->
            press(host, host.kit.text(R.string.themes_remove))
            press(host, host.kit.text(R.string.app_remove))
        }
    },
    "ThemesSaved" to { themes(CLASSIC) { host -> press(host, host.kit.text(R.string.themes_save) + ". " + host.kit.text(R.string.themes_save_note)) } },
)

private const val CLASSIC = "classic-dials"
private const val NIGHT_FLIGHT = "night-flight"

private fun tapped(page: Page, names: Kit.() -> List<String>) = Shot(Place.Settings(page)) { host -> host.kit.names().forEach { press(host, it) } }

private fun World.theme(id: String) = looks.themes.first { it.id == id }

/** With an own picture, one of the slides of the design, or without one. */
private fun World.picture(own: Int?, then: (Host) -> Unit = {}): Shot {
    if (own == null) welle.ownPicture.delete() else welle.ownPicture.writeBytes(Art.slide(own).data)
    return Shot(Place.Settings(Page.PICTURE), then = then)
}

/** Only Horizon and Classic Dials are there, and one of them is in use. */
private fun World.themes(used: String, then: (Host) -> Unit = {}): Shot {
    looks.themes = looks.themes.filter { it.id != NIGHT_FLIGHT }
    looks.use(theme(used))
    return Shot(Place.Settings(Page.LOOK), Place.Themes(), then = then)
}

/** The colours follow the settings, as they really do. */
private fun World.follow() {
    prefs.changes += { name ->
        when (name) {
            Prefs::accent.name -> looks.accent = prefs.accent
            Prefs::daytime.name -> looks.sky = when (prefs.daytime) {
                Daytime.SUN, Daytime.DAY -> "day"
                Daytime.DEVICE, Daytime.DAWN -> "dawn"
                Daytime.NIGHT -> "night"
                Daytime.DUSK -> "dusk"
            }
        }
    }
}

/** A theme with long names and as many sets as wanted. */
private fun World.long(count: Int): Theme {
    val names = listOf("Walnut", "British racing green", "Sonnenuntergangsrot", "Navy", "Ivory and a little bit of cream", "Dawn", "Mitternachtsblau", "Moss")
    val palettes = looks.themes.flatMap { it.sets }.map { it.palette }
    return Theme("long", "The very long name of a theme, 40 letters", List(count) { ThemeSet(names[it], palettes[it % palettes.size]) }, minOf(3, count - 1), 0)
}

private fun World.many() {
    looks.themes += long(8)
    looks.themes += Theme("one", "Einfarbig", listOf(theme(NIGHT_FLIGHT).sets[2]), 0, 0)
    looks.use(long(8))
}
