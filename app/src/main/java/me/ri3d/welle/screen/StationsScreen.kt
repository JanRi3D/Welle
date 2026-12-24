package me.ri3d.welle.screen

import android.net.Uri
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Song
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Group
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.allowFiles

/** What stands on the right of the station screen: a list of stations, the presets or the songs. */
interface StationPage {
    val view: View

    /** The number of the first station, place or song that can be seen. */
    var first: Int
}

/** The stations by group with a search, the presets in the listener's order, and the songs that were kept. */
class StationsScreen(host: Host, private val place: Place.Stations) : Screen(host) {
    private val p = host.palette
    private val prefs = app.prefs
    private val radio = app.radio
    private val library = app.library
    private val groups = StationGroups(library, kit.text(R.string.radio_web))
    private var entries = emptyList<StationRail.Entry>()

    /** What a rebuilt screen has to find again besides what the place itself knows. */
    private class Kept {
        var first = 0

        /** The place of the preset that is about to be moved, or -1. */
        var lifted = -1

        /** The id of the station whose place is being chosen. */
        var asked: String? = null

        /** The songs that are in a file by now. */
        var saved: List<Song>? = null

        /** Songs are on their way into a file. */
        var saving = false
    }

    private val kept = place.kept as? Kept ?: Kept().also { place.kept = it }

    /** There is room as in the design. If not, the groups are narrower and the buttons have their words under the icons. */
    private val roomy = host.width / kit.k >= 1500
    private val railWide = if (roomy) 400f else 296f
    private val side = if (roomy) 56f else 28f
    private val pageWide = host.width / kit.k - railWide - 2 * side
    private val high = host.height / kit.k

    private val frame = Board(kit).apply { fill = p.sky }
    override val view: View get() = frame
    override val sides get() = p.ground to p.sky

    private val rail = frame.add(StationRail(kit, p, roomy, host::radio, ::open), 0f, 0f, railWide, high)
    private val head = frame.add(
        StationHead(
            kit, p, roomy, ::typed,
            scan = { host.go(Place.Scan()) }, web = { host.go(Place.Web()) },
            order = { edit(true) }, done = { edit(false) }, save = ::saveSongs, home = host::home,
        ),
        railWide + side, TOP, pageWide, HEAD,
    ).also { it.search.text = place.words }

    private val list by lazy {
        val fit = StationNameFit(kit)
        StationList(kit, p, pageWide, { StationCard(kit, p, fit, ::listen, ::star, ::ask) }, ::fill, head.search::leave)
    }
    private val tiles by lazy { StationTiles(kit, p, library, prefs.presetLayout.perPage, kept.lifted, ::listen, ::ask) }
    private val songs by lazy { StationSongs(kit, p, pageWide, library.songs.size, library::forget) }
    private var page: StationPage? = null

    private var visible = false
    private var playing: String? = null
    private var stream = ""
    private var question: StationPlaces? = null

    private val onRadio: (RadioState) -> Unit = { if (it.station?.id != playing || it.stream != stream) show() }
    private val onLibrary: (Library) -> Unit = {
        entries = entries()
        show()
        // A scan in the background can change the presets while a place is being chosen.
        val asked = question
        if (asked != null && asked.presets != library.presets) askAgain()
    }

    override fun shown() {
        visible = true
        radio.changes += onRadio
        library.changes += onLibrary
        entries = entries()
        val fresh = page == null
        show()
        if (fresh) {
            page?.first = kept.first
            rail.reveal()
        }
        if (kept.asked != null) askAgain()
    }

    override fun focus() = rail.focus()

    override fun hidden() {
        visible = false
        radio.changes -= onRadio
        library.changes -= onLibrary
        kept.first = page?.first ?: 0
        kept.lifted = (page as? StationTiles)?.lifted ?: -1
        if (question != null) host.hideSheet()
    }

    override fun back(): Boolean {
        if (!place.edit) return false
        edit(false)
        return true
    }

    // What the listener does

    private fun open(group: Group) {
        head.search.leave()
        place.group = group
        place.edit = false
        place.words = ""
        head.search.text = ""
        kept.saved = null
        show()
        page?.first = 0
    }

    private fun typed(words: String) {
        if (words == place.words) return
        place.words = words
        show()
        page?.first = 0
    }

    private fun edit(on: Boolean) {
        head.search.leave()
        place.edit = on
        show()
    }

    private fun listen(station: Station) {
        radio.play(station)
        host.radio()
    }

    /** Saves a station at the first free place. Asks if it has a place already, or if none is free. */
    private fun star(station: Station) {
        val free = library.freeSlot(prefs.slots)
        if (library.slotOf(station.id) < 0 && free >= 0) library.setPreset(free, station.id) else ask(station)
    }

    private fun ask(station: Station) {
        val question = StationPlaces(host, station)
        host.show(question.sheet)
        this.question = question
        kept.asked = station.id
        question.sheet.closed = {
            this.question = null
            // When something covers the screen, the question comes back with it.
            if (visible) kept.asked = null
        }
    }

    private fun askAgain() {
        val station = library[kept.asked]
        kept.asked = null
        if (station != null) ask(station) else host.hideSheet()
    }

    private fun saveSongs() {
        val songs = library.songs
        // The answer may have come to the screen that was here before the colours changed.
        if (kept.saving || songs == kept.saved) return show()
        host.allowFiles { granted ->
            if (!granted) return@allowFiles host.say(kit.text(R.string.app_no_files))
            val times = StationSongTimes.of(kit, app.now())
            kept.saving = true
            app.storage.save(Folder.DOCUMENTS, "welle-songs.txt", "text/plain", { it.write(times.list(songs).toByteArray()) }) { name ->
                kept.saving = false
                if (name == null) host.say(kit.text(R.string.app_not_saved)) else kept.saved = songs
                if (visible) show()
            }
        }
    }

    // What there is to see

    private fun entries(): List<StationRail.Entry> {
        fun entry(group: Group, name: Int, note: Int, count: Int = groups.of(group).size) = StationRail.Entry(group, kit.text(name), kit.text(note), count)
        val ensembles = if (prefs.details) groups.ensembles() else emptyList()
        return listOf(
            entry(Group.Presets, R.string.stations_presets, R.string.stations_presets_note),
            entry(Group.All, R.string.stations_all, R.string.stations_all_note),
            entry(Group.Dab, R.string.stations_dab, R.string.stations_dab_note),
        ) + ensembles.map {
            val group = Group.Ensemble(it.id)
            StationRail.Entry(group, it.name, "${Band.channel(it.khz)} · ${Band.mhz(it.khz)} MHz", groups.of(group).size)
        } + listOf(
            entry(Group.Web, R.string.radio_web, R.string.stations_web_note),
            entry(Group.Songs, R.string.stations_songs, R.string.stations_songs_note, library.songs.size),
        )
    }

    private fun show() {
        playing = radio.state.station?.id
        stream = radio.state.stream
        // The ensemble that was open is gone since the last scan, or the listener no longer wants to see the ensembles.
        if (entries.none { it.group.isSame(place.group) }) place.group = Group.Dab
        when {
            place.group == Group.Songs -> showSongs()
            place.group == Group.Presets && place.words.isBlank() && (place.edit || library.presets.any { it != null }) -> showPresets()
            else -> showStations()
        }
    }

    private fun showSongs() {
        turnTo(songs)
        songs.show(library.songs, app.now())
        head.forSongs(any = library.songs.isNotEmpty(), saved = library.songs == kept.saved)
        rail.show(entries, Group.Songs)
    }

    private fun showPresets() {
        turnTo(tiles)
        tiles.show(StationPlaceGrid.count(prefs, library), place.edit, playing)
        head.forPresets(place.edit)
        rail.show(entries, Group.Presets)
    }

    private fun showStations() {
        // Whoever looks for a station wants to find it, no matter which group is open.
        val searching = place.words.isNotBlank()
        val found = if (searching) groups.find(place.words) else groups.of(place.group)
        val nothing = when {
            searching -> R.string.stations_none_match
            place.group == Group.Presets -> R.string.stations_none_preset
            place.group == Group.Web -> R.string.stations_none_web
            place.group == Group.All -> R.string.stations_none
            else -> R.string.stations_none_dab
        }
        turnTo(list)
        list.show(found, kit.text(nothing), hinted = searching || found.isNotEmpty())
        head.forStations()
        rail.show(entries, if (searching) null else place.group)
    }

    private fun turnTo(next: StationPage) {
        if (page === next) return
        page?.view?.visibility = View.GONE
        page = next
        if (next.view.parent != null) next.view.visibility = View.VISIBLE
        else frame.add(next.view, railWide + side, TOP + HEAD + TOP, pageWide, high - TOP - HEAD - TOP)
    }

    private fun fill(card: StationCard, station: Station) = card.show(station, library.slotOf(station.id), station.id == playing, note(station))

    /** The small line under a name. There is none unless something is wrong or the listener wants the technical details. */
    private fun note(station: Station): String {
        if (station.missing) return kit.text(R.string.stations_missing)
        if (!prefs.details) return ""
        // What a web station sends is only known while it plays.
        if (station.isWeb) return if (station.id == playing && stream.isNotEmpty()) kit.text(R.string.radio_web) + " · " + stream else Uri.parse(station.url).host.orEmpty()
        val here = place.group as? Group.Ensemble
        val spot = station.spots.find { it.ensembleId == here?.id } ?: station.spots.firstOrNull() ?: return ""
        return listOf(spot.ensemble, Band.channel(spot.khz)).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private companion object {
        const val TOP = 14f
        const val HEAD = 114f
    }
}
