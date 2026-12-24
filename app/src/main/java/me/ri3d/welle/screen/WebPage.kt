package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Segments
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.WebTab
import java.util.Locale

/** The frame of the pages for web radio, with a tab for each of them. What was typed and found stays when one changes tabs. */
abstract class WebPage(host: Host, place: Place.Web) : SettingsScreen(host, Page.WEB, host.kit.text(R.string.web_title)) {
    /** The listener came from another page and not from another tab. */
    private val isFirst = place.kept == null
    protected val desk = place.kept as? WebDesk ?: WebDesk(app.search, app.prefs, homeCountry()).also { place.kept = it }
    private val tabs = Segments(
        kit, kit.texts(R.array.web_tabs).toList(), place.tab.ordinal, 60f, if (narrow) 22f else 24f, if (narrow) 13f else 30f, 20f,
    ) { i ->
        host.swap(Place.Web(WebTab.entries[i]).also { it.kept = desk })
    }
    private var question: Sheet? = null

    init {
        head(tabs.centred(kit, tabs.tall), tabs.wide)
    }

    /** The code of the country that the device is set to, or empty. A few languages have the number of a region there. */
    private fun homeCountry() = Locale.getDefault().country.takeIf { it.length == 2 }.orEmpty()

    /** Asks something on top of the page. The question goes away with the page. */
    protected fun ask(sheet: Sheet) {
        host.show(sheet)
        question = sheet
        sheet.closed = { question = null }
    }

    /** Takes a station out of the list, after a question if it is a preset. */
    protected fun remove(station: Station) {
        val slot = app.library.slotOf(station.id)
        if (slot < 0) return app.library.remove(station.id)
        ask(
            Sheet(kit).title(text(R.string.radio_is_preset, station.name, slot + 1)).prose(text(R.string.web_remove_preset)).buttons(
                Triple(text(R.string.app_remove), Sheet.Style.DANGER) {
                    host.hideSheet()
                    app.library.remove(station.id)
                },
                Triple(text(R.string.app_cancel), Sheet.Style.PLAIN) { host.hideSheet() },
            ),
        )
    }

    /** A knob that changed the tab goes on from there. */
    override fun focus() {
        if (isFirst) super.focus() else (0 until tabs.childCount).map(tabs::getChildAt).first { it.isSelected }.requestFocus()
    }

    override fun hidden() {
        if (question != null) host.hideSheet()
    }
}
