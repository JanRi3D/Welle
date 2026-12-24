package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.begin
import me.ri3d.welle.look.Palette
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight

/** Opens a playlist from a file or an address and offers the stations in it. */
class WebPlaylistPage(host: Host, place: Place.Web) : WebPage(host, place) {
    private val opening = desk.opening

    private val fileTitle = title(R.string.web_from_file)
    private val choose = body.add(strongKey(text(R.string.web_choose_file), Glyph.FOLDER) { host.pickFile(ENDINGS, opening::open) }).apply {
        radius = 22f
        iconSize = if (narrow) 32f else 38f
        textSize = if (narrow) 27f else 32f
        gap = 16f
    }
    private val addressTitle = title(R.string.web_from_address)
    private val address = body.add(WebField(kit, WebField.HTTPS, opening.address, isAddress = true, done = ::load))
    private val loadKey = body.add(plainKey(text(R.string.web_load), tap = ::load)).apply { textSize = 27f }
    private val wrong = body.add(Label(kit, 21f, Weight.REGULAR, 28f, Palette.DANGER_TEXT, maxLines = 3))
    private val note = body.add(Label(kit, 20f, Weight.REGULAR, 27f, P.muted, maxLines = 4)).also { it.text = text(R.string.web_endings) }

    private val listTitle = title()
    private val allKey = body.add(Key(kit)).apply {
        text = text(R.string.web_add_all)
        textSize = 21f
        ink = P.fg
        radius = 18f
        icon = Glyph.PLUS
        iconSize = 24f
        stroke = 2.2f
        gap = 10f
        onTap(::addAll)
    }
    private val hits = WebHits(app.library, kit, ::remove)
    private val message = body.add(Label(kit, 30f, Weight.MEDIUM, 40f, P.fg, maxLines = 4))

    private val onOpening: (WebOpening) -> Unit = { show() }
    private val onLibrary: (Library) -> Unit = { showAddAll() }

    init {
        body.add(hits.view)
        address.typed = { complain("") }
        body.arranged { w, h -> if (narrow) onTop(w, h) else beside(w, h) }
    }

    private fun title(id: Int? = null) = body.add(Label(kit, 20f, Weight.SEMIBOLD, 26f, P.muted)).also { if (id != null) it.text = text(id) }

    /** What opens a playlist stands in a column of its own. */
    private fun Board.beside(w: Float, h: Float) {
        val left = (w - GAP) / 3.4f
        fileTitle.at(0f, 12f, left, 26f)
        choose.at(0f, 46f, left, 104f)
        addressTitle.at(0f, 180f, left, 26f)
        address.at(0f, 214f, left, KEY)
        wrong.at(0f, 300f, left, wrong.tall(left))
        val y = 302 + if (wrong.text.isEmpty()) 0f else wrong.tall(left) + 10
        loadKey.at(0f, y, left, KEY)
        note.at(0f, y + KEY + 16, left, note.tall(left))
        list(left + GAP, 0f, w, h)
    }

    /** What opens a playlist stands in one row above the stations. */
    private fun Board.onTop(w: Float, h: Float) {
        val chooseWide = choose.wide() + 60
        val loadWide = loadKey.wide() + 72
        val x = chooseWide + 24
        fileTitle.at(0f, 12f, chooseWide, 26f)
        choose.at(0f, 46f, chooseWide, KEY)
        addressTitle.at(x, 12f, w - x, 26f)
        address.at(x, 46f, w - x - 14 - loadWide, KEY)
        loadKey.at(w - loadWide, 46f, loadWide, KEY)
        // What is wrong with the address takes the place of the note.
        wrong.at(0f, 132f, w, 28f)
        note.at(0f, 132f, w, 27f)
        note.visibility = if (wrong.text.isEmpty()) View.VISIBLE else View.GONE
        list(0f, 166f, w, h)
    }

    private fun Board.list(x: Float, y: Float, right: Float, bottom: Float) {
        val addWide = allKey.wide() + 32
        listTitle.at(x, y + 12, right - x - addWide, 26f)
        allKey.at(right - addWide, y, addWide, TITLE)
        hits.view.at(x, y + TITLE, right - x, bottom - y - TITLE)
        message.at(x, y + TITLE, right - x, message.tall(right - x))
    }

    private fun load() {
        address.leave()
        val typed = WebSearch.address(address.text)
        if (typed != null) opening.open(typed) else complain(text(R.string.web_wrong_address))
    }

    private fun complain(what: String) {
        if (wrong.text == what) return
        wrong.text = what
        body.rearrange()
    }

    private fun addAll() {
        val missing = opening.playlist?.stations.orEmpty().filterNot(hits::isKnown)
        // Together, because the library sorts and saves everything each time it changes.
        app.library.merge(missing.map { it.station() }, ScanMode.ADD)
    }

    private fun show() {
        val playlist = opening.playlist
        val stations = playlist?.stations.orEmpty()
        hits.show(stations, opening.first)
        listTitle.text = if (playlist == null) "" else kit.count(R.plurals.web_playlist, stations.size, stations.size, short(playlist.name))
        message.text = when {
            opening.isLoading -> text(R.string.web_loading)
            stations.isNotEmpty() -> ""
            else -> text(
                when (opening.origin) {
                    WebOpening.Origin.NONE -> R.string.web_playlist_first
                    WebOpening.Origin.FILE -> R.string.web_bad_file
                    WebOpening.Origin.ADDRESS -> R.string.web_bad_address
                },
            )
        }
        showAddAll()
        body.rearrange()
    }

    /** Leaves room for the number of stations behind the name of a playlist. */
    private fun short(name: String) = if (name.length > LONGEST) name.begin(LONGEST - 1) + "…" else name

    private fun showAddAll() {
        val stations = opening.playlist?.stations.orEmpty()
        val isUseful = stations.size in 2..MOST_AT_ONCE && !stations.all(hits::isKnown)
        // A knob goes on in the list when the button under it goes away.
        if (!isUseful && allKey.isFocused) hits.view.requestFocus()
        allKey.visibility = if (isUseful) View.VISIBLE else View.GONE
    }

    override fun shown() {
        opening.changes += onOpening
        hits.shown()
        app.library.changes += onLibrary
        show()
        opening.shown()
    }

    override fun hidden() {
        super.hidden()
        opening.changes -= onOpening
        app.library.changes -= onLibrary
        hits.hidden()
        opening.hidden()
        opening.address = address.text
        opening.first = hits.first
    }

    private companion object {
        val ENDINGS = listOf("m3u", "m3u8", "pls")
        const val GAP = 56f
        const val KEY = 76f
        const val TITLE = 46f
        const val LONGEST = 40

        /** Lists of thousands of stations are there to choose from, not to have all of them. */
        const val MOST_AT_ONCE = 200
    }
}
