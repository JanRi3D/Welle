package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.screen.LogosTally.State
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.allowFiles

/** Gets the logos of the stations, all at once or one by one. */
class LogosPage(host: Host, private val place: Place = Place.Settings(Page.LOGOS)) : SettingsScreen(host, Page.LOGOS, host.kit.text(R.string.logos_title)) {
    private val logos = app.logos
    private val library = app.library

    /** The ids of the stations that have a logo. */
    private val withLogo = HashSet<String>()

    private val key = strongKey("", tap = ::startOrStop)
    private val line = Label(kit, 23f, Weight.MEDIUM, 30f, P.fg, maxLines = 2)
    private val bar = Board(kit).apply {
        fill = P.edge
        radius = BAR / 2
    }
    private val filled = bar.add(Board(kit)).apply {
        fill = P.fg
        radius = BAR / 2
    }
    private var part = 0f
    private val small = Label(kit, 20f, Weight.REGULAR, 27f, P.muted, maxLines = 4)
    private val saver: Row
    private val getting = Column(kit)
    private val scroll = body.add(Scroll(kit, getting, getting::high))

    private val changing = body.add(Column(kit))
    private val heading = changing.heading("")
    private val nothing = changing.prose("", above = 0f, size = 23f, line = 30f, color = Palette.PROSE)
    private val grid = changing.part(Grid(kit, if (narrow) 2 else 3, 12f, 118f, { LogosCard(kit, narrow, ::ask) }, ::fill), most = Float.MAX_VALUE) { 0f }

    private var asking = false
    private var saving = false

    private val onLibrary: (Library) -> Unit = { showStations() }
    private val onLoad: (LogoLoad) -> Unit = { showLoad() }

    /** Mostly this only tells that a logo was read from the disk, and that is up to the tiles. */
    private val onLogo: (String) -> Unit = { id ->
        val isNews = library[id] != null && (if (logos.has(id)) withLogo.add(id) else withLogo.remove(id))
        if (isNews) showLoad()
    }

    init {
        bar.arranged { w, h -> filled.at(0f, 0f, w * part, h) }
        getting.heading(text(R.string.logos_get))
        getting.part(key) { 104f }
        getting.part(line, above = 14f) { line.tall(it) }
        getting.part(bar, above = 10f) { BAR }
        getting.part(small, above = 14f) { small.tall(it) + 14 }
        getting.link(text(R.string.logos_open), text(R.string.logos_open_note), tap = ::openPack)
        saver = getting.link(text(R.string.logos_save), text(R.string.logos_save_note), tap = ::savePack)
        body.arranged { w, h ->
            val gap = if (narrow) 32f else 56f
            val wide = maxOf(300f, (w - gap) / 3.6f)
            scroll.at(0f, 0f, wide, h)
            changing.at(wide + gap, 0f, w - wide - gap, h)
        }
    }

    override fun shown() {
        library.changes += onLibrary
        logos.changes += onLogo
        logos.loadChanges += onLoad
        showStations()
        (place.kept as? Int)?.let(grid::setSelection)
    }

    override fun hidden() {
        library.changes -= onLibrary
        logos.changes -= onLogo
        logos.loadChanges -= onLoad
        place.kept = grid.firstVisiblePosition
        if (asking) host.hideSheet()
    }

    /** The presets come first, then all others from A to Z. */
    private fun showStations() {
        val presets = library.presets.mapNotNull { library[it] }
        val stations = presets + (library.stations - presets.toSet())
        withLogo.clear()
        stations.map { it.id }.filterTo(withLogo, logos::has)
        grid.items = stations
        heading.text = if (stations.isEmpty()) "" else text(R.string.logos_change)
        nothing.text = if (stations.isEmpty()) text(R.string.logos_no_stations_note) else ""
        changing.rearrange()
        showLoad()
    }

    private fun showLoad() {
        val tally = LogosTally.of(logos.load, grid.items.size, withLogo, isStopped = logos.load === stopped)
        val isRunning = tally.state == State.RUNNING
        key.showLarge(text(if (isRunning) R.string.logos_stop else R.string.logos_download), isRunning)
        line.text = when (tally.state) {
            State.EMPTY -> text(R.string.logos_no_stations)
            State.RESTING -> text(R.string.logos_there, tally.done, tally.total)
            State.NO_ANSWER -> text(R.string.logos_no_answer)
            else -> kit.count(R.plurals.logos_progress, tally.logos, tally.done, tally.total, tally.logos)
        }
        small.text = when (tally.state) {
            State.BROKEN_OFF -> text(R.string.logos_broken_off)
            State.NO_ANSWER -> text(R.string.logos_no_answer_note)
            else -> text(R.string.logos_source)
        }
        part = tally.part
        bar.rearrange()
        scroll.refresh()
        for (i in 0 until grid.childCount) {
            val card = grid.getChildAt(i) as LogosCard
            card.station?.let { fill(card, it) }
        }
    }

    private fun fill(card: LogosCard, station: Station) {
        val hasLogo = station.id in withLogo
        card.show(station, LogosTally.note(logos.load, station.id, hasLogo), hasLogo)
    }

    private fun startOrStop() = when {
        logos.load.running -> {
            logos.stopDownload()
            stopped = logos.load
            showLoad()
        }
        library.stations.isEmpty() -> host.say(text(R.string.logos_no_stations_note))
        else -> logos.download()
    }

    private fun ask(station: Station) {
        val choose = Triple(text(R.string.logos_choose), Sheet.Style.STRONG) {
            host.hideSheet()
            host.pickFile(PICTURES) { file ->
                logos.set(station.id, file) { ok -> if (!ok) host.say(text(R.string.logos_no_picture, file.name)) }
            }
        }
        val remove = Triple(text(R.string.logos_remove), Sheet.Style.DANGER) {
            host.hideSheet()
            logos.remove(station.id)
        }
        val cancel = Triple(text(R.string.app_cancel), Sheet.Style.PLAIN, host::hideSheet)
        val buttons = if (logos.has(station.id)) arrayOf(choose, remove, cancel) else arrayOf(choose, cancel)
        val sheet = Sheet(kit).title(text(R.string.logos_of, station.name)).buttons(*buttons, above = 26f)
        sheet.closed = { asking = false }
        host.show(sheet)
        asking = true
    }

    private fun openPack() = host.pickFile(listOf("zip")) { file ->
        host.say(text(R.string.logos_opening))
        logos.openPack(file) { count ->
            host.say(
                when (count) {
                    null -> text(R.string.logos_no_pack, file.name)
                    0 -> text(R.string.logos_none_fits)
                    else -> kit.count(R.plurals.logos_opened, count, count)
                },
            )
        }
    }

    private fun savePack() {
        if (saving) return
        if (library.stations.none { logos.has(it.id) }) return host.say(text(R.string.logos_none_to_save))
        host.allowFiles { granted ->
            if (!granted) return@allowFiles host.say(text(R.string.app_no_files))
            saving = true
            saver.hint = text(R.string.logos_saving)
            logos.savePack { name ->
                saving = false
                saver.hint = text(R.string.logos_save_note)
                host.say(if (name != null) text(R.string.logos_saved, name) else text(R.string.app_not_saved))
            }
        }
    }

    private companion object {
        const val BAR = 10f
        val PICTURES = listOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

        /** The download that the listener stopped. It must not look like one that broke off, not even when they come back to the page. */
        var stopped: LogoLoad? = null
    }
}
