package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.WebTab
import me.ri3d.welle.ui.Weight

/** The web stations in the station list: whether they still answer, and a bin for those that do not. */
class WebMinePage(host: Host, place: Place.Web = Place.Web(WebTab.MINE)) : WebPage(host, place) {
    private val tests = desk.tests
    private val stations = body.add(
        Grid<Station, WebOwnCard>(kit, if (narrow) 1 else 2, 12f, WebCard.HIGH, { WebOwnCard(kit, tests, ::remove) }) { card, station -> card.show(station) },
    )
    private val message = body.add(Label(kit, 30f, Weight.MEDIUM, 40f, P.fg, maxLines = 3))

    private val onLibrary: (Library) -> Unit = { showStations() }
    private val onTests: (WebTests) -> Unit = {
        for (i in 0 until stations.childCount) (stations.getChildAt(i) as WebOwnCard).showTest()
    }

    init {
        body.arranged { w, h ->
            stations.at(0f, TOP, w, h - TOP)
            message.at(0f, TOP, w, message.tall(w))
        }
    }

    private fun showStations() {
        val now = app.library.stations.filter { it.isWeb }
        if (now != stations.items) stations.items = now
        message.text = if (now.isEmpty()) text(R.string.web_none_yet) else ""
        body.rearrange()
    }

    override fun shown() {
        app.library.changes += onLibrary
        tests.changes += onTests
        showStations()
        stations.setSelection(tests.first)
        tests.shown()
    }

    override fun hidden() {
        super.hidden()
        app.library.changes -= onLibrary
        tests.changes -= onTests
        tests.hidden()
        tests.first = stations.firstVisiblePosition
    }

    private companion object {
        const val TOP = 22f
    }
}

/** One of the listener's own web stations, with a button to test it and one to remove it. */
private class WebOwnCard(kit: Kit, private val tests: WebTests, remove: (Station) -> Unit) : WebCard(kit) {
    private var station: Station? = null
    private val test = button { station?.let(tests::test) }
    private val bin = button { station?.let(remove) }.apply {
        icon = Glyph.BIN
        iconSize = 30f
        stroke = 1.8f
    }

    fun show(station: Station) {
        this.station = station
        bin.contentDescription = kit.text(R.string.web_remove_station, station.name)
        showTest()
    }

    fun showTest() {
        val station = station ?: return
        val sends = tests.result(station.id)
        val outcome = when {
            tests.isRunning(station.id) -> R.string.web_testing
            sends != null -> R.string.web_stream_ok
            tests.isDone(station.id) -> R.string.web_no_answer
            else -> null
        }
        test.text = kit.text(outcome ?: R.string.web_test)
        test.ink = if (outcome == R.string.web_no_answer) Palette.DANGER_TEXT else Palette.SETTINGS.fg
        test.contentDescription = kit.text(R.string.web_test_station, station.name) + if (outcome == null) "" else ". " + test.text
        describe(station, listOfNotNull(WebHit("", station.url).host, sends?.toString()).joinToString(" · "))
        rearrange()
    }

    override fun placeKeys(w: Float, h: Float): Float {
        val top = (h - KEY) / 2
        val wide = test.wide() + 48
        val x = w - PAD - KEY - GAP - wide
        bin.at(w - PAD - KEY, top, KEY, KEY)
        test.at(x, top, wide, KEY)
        return x
    }
}
