package me.ri3d.welle.demo

import me.ri3d.welle.R
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.net.Playlist
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.Usage
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.screen.WebDesk
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Monogram
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.WebTab
import java.util.Calendar

/** The pages for web radio and for the search service. */
val webBoards: Boards = mapOf(
    "WebFind" to { find(SOMA) { soma() } },
    "WebCountry" to { find(SOMA, { press(it, choice(it, R.string.web_country, R.string.web_all_countries)) }) { soma() } },
    "WebFile" to {
        val list = listOf(
            hit("Harbour FM", "https://stream.example.org/harbour", 1), hit("Night Line", "https://stream.example.org/night", 3),
            hit("Jazz Cellar", "https://radio.example.net/jazz", 2), hit("Old Town Radio", "https://radio.example.net/old", 0),
        )
        library.add(list[0].station())
        search.playlist = Playlist("my-stations.m3u", list)
        web(WebTab.PLAYLIST) { opening.open(NoFile("my-stations.m3u")) }
    },
    "WebAdd" to { web(WebTab.BY_HAND) },
    "WebMine" to { web(WebTab.MINE) { tests.test(list[12].station) } },
    "WebServer" to { Shot(Place.Web(), Place.SearchService()) },
    "WebData" to { data(day = 1) },

    // What the design has no picture of
    "WebPopular" to { find(many()) },
    "WebGenre" to { find(SOMA, { press(it, choice(it, R.string.web_genre, R.string.web_all_genres)) }) { soma() } },
    "WebSearching" to { silent { finding.words = "Soma" } },
    "WebNothing" to { find(emptyList()) { finding.words = "Xylophon"; finding.search() } },
    "WebNoService" to { find(null) { finding.words = "Soma"; finding.search() } },
    "WebFileFirst" to { web(WebTab.PLAYLIST) },
    "WebFileBad" to { web(WebTab.PLAYLIST) { opening.address = "https://example.org/"; opening.open("https://example.org/") } },
    "WebFileWrong" to { web(WebTab.PLAYLIST, { press(it, it.kit.text(R.string.web_load)) }) { opening.address = "my stations" } },
    "WebFileMany" to {
        search.playlist = Playlist("https://example.org/a-very-long-name-of-a-playlist-from-the-internet.m3u8", many())
        web(WebTab.PLAYLIST) { opening.open("https://example.org/") }
    },
    "WebAddWrong" to { web(WebTab.BY_HAND, { press(it, it.kit.text(R.string.web_add_and_play)) }) { name = "Groove Salad"; stream = "Groove Salad" } },
    "WebMineNone" to { empty(); web(WebTab.MINE) },
    "WebMineSilent" to { search.tested = null; web(WebTab.MINE) { tests.test(list[14].station) } },
    "WebMineAsk" to { web(WebTab.MINE, { pressInList(it, it.kit.text(R.string.web_remove_station, "FIP")) }) },
    "WebMineMany" to { library.merge(many().map { it.station() }, ScanMode.ADD); web(WebTab.MINE) },
    "WebServerWrong" to { Shot(Place.Web(), Place.SearchService().apply { kept = "radio" }) { press(it, it.kit.text(R.string.web_save)) } },
    "WebDataDay" to { data(day = 15) },
)

private val SOMA = listOf(
    hit("Groove Salad", "https://ice1.somafm.com/groovesalad", 5), hit("Drone Zone", "https://ice1.somafm.com/dronezone", 4),
    hit("Space Station Soma", "https://ice1.somafm.com/spacestation", 3), hit("Secret Agent", "https://ice1.somafm.com/secretagent", 0),
    hit("Lush", "https://ice1.somafm.com/lush", 1), hit("Beat Blender", "https://ice1.somafm.com/beatblender", 2),
    hit("Indie Pop Rocks!", "https://ice1.somafm.com/indiepop", 0), hit("Left Coast 70s", "https://ice1.somafm.com/seventies", 5),
)

private fun WebDesk.soma() {
    finding.words = "Soma"
    finding.search()
}

private fun World.web(tab: WebTab, then: (Host) -> Unit = {}, desk: WebDesk.() -> Unit = {}) =
    Shot(Place.Web(tab).apply { kept = WebDesk(search, prefs, "DE").apply(desk) }, then = then)

private fun World.find(hits: List<WebHit>?, then: (Host) -> Unit = {}, desk: WebDesk.() -> Unit = {}): Shot {
    search.hits = hits
    return web(WebTab.FIND, then, desk)
}

/** The service never answers. */
private fun World.silent(desk: WebDesk.() -> Unit): Shot {
    val waiting = object : WebSearch by search {
        override fun find(name: String, country: String, genre: String, done: (List<WebHit>?) -> Unit) = Unit
        override fun test(station: Station, done: (StreamInfo?) -> Unit) = Unit
    }
    return Shot(Place.Web().apply { kept = WebDesk(waiting, prefs, "DE").apply(desk).also { it.finding.search() } })
}

private fun World.data(day: Int): Shot {
    prefs.dataFromDay = day
    meter.month = Usage(web = 360_000_000, dab = 52_000_000)
    meter.lastMonth = Usage(web = 1_100_000_000)
    meter.since = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, day)
    }.timeInMillis
    return web(WebTab.DATA)
}

/** Presses something in a list, which has no cells before the first layout. */
private fun pressInList(host: Host, name: String) {
    host.activity.window.decorView.postDelayed({ press(host, name) }, 150)
}

/** What a field with choices is called while it shows this one. */
private fun choice(host: Host, name: Int, chosen: Int) = host.kit.text(name) + ": " + host.kit.text(chosen)

/** A hundred stations with all kinds of names. */
private fun many() = List(100) { i ->
    val name = listOf("Radio Paradise Main Mix (320k AAC)", "FFH", "Deutschlandfunk Kultur", "WDR 2 Rhein und Ruhr", "1LIVE", "Österreich 1", "MDR SACHSEN – Das Sachsenradio")[i % 7]
    WebHit(if (i < 7) name else "$name $i", "https://stream-${i % 5}.a-station-with-a-long-address.example.org/$i")
}

/** An address that gives the tile of the station the colour it has in the design. */
private fun hit(name: String, address: String, tint: Int): WebHit =
    generateSequence(1) { it + 1 }.map { WebHit(name, "$address/$it") }.first { Monogram.tint(it.station()) == Palette.TINTS[tint] }
