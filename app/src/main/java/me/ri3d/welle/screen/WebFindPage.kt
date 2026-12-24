package me.ri3d.welle.screen

import android.view.inputmethod.EditorInfo
import me.ri3d.welle.R
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Weight

/** Finds web stations by their name, their country and their genre. */
class WebFindPage(host: Host, place: Place.Web) : WebPage(host, place) {
    private val finding = desk.finding
    private val countries = WebChoices.countries(kit, finding.home)
    private val genres = WebChoices.genres(kit)

    private val name = WebField(kit, text(R.string.web_any_name), finding.words) { search() }
    private val country = WebSelect(kit, text(R.string.web_country)) {
        choose(R.string.web_country, countries, finding.country) { finding.country = it }
    }
    private val genre = WebSelect(kit, text(R.string.web_genre)) {
        choose(R.string.web_genre, genres, finding.genre) { finding.genre = it }
    }
    private val go = body.add(strongKey(if (narrow) "" else text(R.string.web_search), Glyph.SEARCH, ::search)).apply {
        iconSize = 32f
        stroke = 2.2f
        textSize = 27f
        contentDescription = text(R.string.web_search)
    }

    /** What the list is, while nobody has searched for anything yet. */
    private val caption = body.add(Label(kit, 21f, Weight.MEDIUM, 28f, P.muted))
    private val hits = WebHits(app.library, kit, ::remove)
    private val message = body.add(Label(kit, 30f, Weight.MEDIUM, 40f, P.fg, maxLines = 3))

    private val service = body.add(Label(kit, 21f, Weight.MEDIUM, 25f, P.muted, middle = true))
    private val change = body.add(Key(kit)).apply {
        text = text(R.string.web_change)
        textSize = 21f
        ink = P.fg
        radius = 18f
        tail = Glyph.CHEVRON
        tailSize = 24f
        gap = 10f
        onTap { host.go(Place.SearchService()) }
    }

    private val onFinding: (WebFinding) -> Unit = { show() }

    init {
        val fields = listOf(R.string.web_name to name, R.string.web_country to country, R.string.web_genre to genre)
            .map { (title, control) -> body.add(WebNamed(kit, text(title), control)) }
        body.add(hits.view)
        name.action = EditorInfo.IME_ACTION_SEARCH
        service.text = text(R.string.web_service, WebHit("", app.prefs.searchService).host)
        body.arranged { w, h ->
            val goWide = if (narrow) KEY else go.wide() + 76
            val select = if (narrow) 230f else 270f
            val wide = w - goWide - 2 * select - 3 * GAP
            fields[0].at(0f, TOP, wide, WebNamed.HIGH)
            fields[1].at(wide + GAP, TOP, select, WebNamed.HIGH)
            fields[2].at(wide + select + 2 * GAP, TOP, select, WebNamed.HIGH)
            val under = TOP + WebNamed.HIGH
            go.at(w - goWide, under - KEY, goWide, KEY)
            caption.at(0f, under + 12, w, 28f)
            val top = under + if (caption.text.isEmpty()) 20 else 50
            val foot = h - FOOT
            hits.view.at(0f, top, w, foot - 8 - top)
            message.at(0f, top, w, message.tall(w))
            val changeWide = change.wide() + 40
            change.at(w - changeWide, foot, changeWide, FOOT)
            service.at(0f, foot, w - changeWide, FOOT)
        }
    }

    private fun search() {
        name.leave()
        finding.words = name.text
        finding.search()
    }

    private fun show() {
        val found = finding.hits
        val isList = finding.isSearching || !found.isNullOrEmpty()
        hits.show(found.orEmpty(), finding.first)
        country.text = countries.first { it.code == finding.country }.name
        genre.text = genres.first { it.code == finding.genre }.name
        caption.text = when {
            !finding.isPopular || !isList -> ""
            finding.home.isEmpty() -> text(R.string.web_popular_all)
            else -> text(R.string.web_popular, countries.first { it.code == finding.home }.name)
        }
        message.text = when {
            finding.isSearching -> text(R.string.web_searching)
            isList -> ""
            found == null -> text(R.string.web_no_service)
            finding.isPopular -> text(R.string.web_start)
            else -> text(R.string.web_nothing)
        }
        body.rearrange()
    }

    /** Lets the listener pick a country or a genre and searches with it. */
    private fun choose(title: Int, choices: List<WebChoice>, chosen: String, take: (String) -> Unit) {
        val keys = choices.map { choice ->
            Key(kit).apply {
                val isChosen = choice.code == chosen
                plate(if (isChosen) P.fg else P.ground, 0, 18f)
                ink = if (isChosen) P.ground else P.fg
                isSelected = isChosen
                text = choice.name
                textSize = 25f
                start = 20f
                onTap {
                    host.hideSheet()
                    if (isChosen) return@onTap
                    take(choice.code)
                    search()
                }
            }
        }
        val head = Board(kit).apply {
            val heading = add(Label(kit, 38f, Weight.SEMIBOLD, 46f, P.fg, middle = true)).also { it.text = text(title) }
            val cancel = add(plainKey(text(R.string.app_cancel)) { host.hideSheet() })
            arranged { w, h ->
                val wide = cancel.wide() + 72
                cancel.at(w - wide, 0f, wide, h)
                heading.at(0f, 0f, w - wide - GAP, h)
            }
        }
        val columns = if (narrow) 4 else 5
        val table = Board(kit).apply {
            keys.forEach(::add)
            arranged { w, _ ->
                val wide = (w - 12 * (columns - 1)) / columns
                keys.forEachIndexed { i, key -> key.at(i % columns * (wide + 12), i / columns * 90f, wide, 78f) }
            }
        }
        ask(Sheet(kit, 1500f, 32f, 42f, 42f).part(head) { 68f }.part(table, 22f) { (keys.size + columns - 1) / columns * 90f - 12 })
        if (!table.isInTouchMode) keys.first { it.isSelected }.requestFocus()
    }

    override fun shown() {
        finding.changes += onFinding
        hits.shown()
        show()
        finding.shown()
    }

    override fun hidden() {
        super.hidden()
        finding.changes -= onFinding
        hits.hidden()
        finding.hidden()
        finding.words = name.text
        finding.first = hits.first
    }

    private companion object {
        const val TOP = 4f
        const val GAP = 14f
        const val KEY = 76f
        const val FOOT = 48f
    }
}
