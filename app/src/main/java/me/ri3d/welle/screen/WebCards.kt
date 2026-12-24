package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight

private val P = Palette.SETTINGS

/** A web station in a list: its logo, its name and a line about it. What can be done with it stands at the right end. */
abstract class WebCard(kit: Kit) : Board(kit) {
    private val tile = add(Tile(kit, 16f, 27f))
    private val name = add(Label(kit, LARGE, Weight.SEMIBOLD, 34f, P.fg, maxLines = 2, least = SMALL))
    private val note = add(Label(kit, 20f, Weight.MEDIUM, 26f, P.muted))

    init {
        fill = P.ground
        radius = 22f
    }

    protected fun describe(station: Station, words: String) {
        tile.station = station
        name.text = station.name
        note.text = words
    }

    protected fun button(tap: () -> Unit) = add(Key(kit)).apply {
        plate(0, P.edge, 18f)
        ink = P.fg
        textSize = 23f
        onTap(tap)
    }

    /** Places the keys and tells where the first of them begins. */
    protected abstract fun placeKeys(w: Float, h: Float): Float

    override fun arrange(w: Float, h: Float) {
        tile.at(PAD + 2, (h - 64) / 2, 64f, 64f)
        val x = PAD + 2 + 64 + GAP
        val wide = placeKeys(w, h) - GAP - x
        // A name that is too long even in small letters gets two lines: those of one broadcaster often differ at the end.
        name.size = LARGE
        while (name.size > SMALL && name.wide() > wide) name.size--
        val isLong = name.wide() > wide
        name.line = if (isLong) 26f else 34f
        val nameHigh = if (isLong) 52f else 34f
        val top = (h - nameHigh - 26) / 2
        // A little less, so that rounding to pixels cannot bring it back to one line.
        name.at(x, top, if (isLong) wide - 4 else wide, nameHigh)
        note.at(x, top + nameHigh, wide, 26f)
    }

    companion object {
        /** The sizes of a name. */
        private const val LARGE = 27f
        private const val SMALL = 23f
        const val HIGH = 92f
        const val PAD = 12f
        const val GAP = 18f
        const val KEY = 68f
    }
}

/** A station that was found, with a button that adds it to the station list or takes it out again. */
class WebHitCard(kit: Kit, tapped: (WebHit) -> Unit) : WebCard(kit) {
    private var hit: WebHit? = null
    private var isAdded = false
    private val key = button { hit?.let(tapped) }.apply {
        icon = Glyph.PLUS
        iconSize = 28f
        stroke = 2.2f
        gap = 12f
    }
    private val add = kit.text(R.string.web_add)
    private val added = kit.text(R.string.web_added)
    private val widest = listOf(add, added).maxOf { key.wide(it) }

    fun show(hit: WebHit, known: Set<String>) {
        this.hit = hit
        describe(hit.station(), hit.host)
        mark(known)
    }

    /** [known] are the addresses of the stations in the list. */
    fun mark(known: Set<String>) {
        val hit = hit ?: return
        isAdded = hit.url in known
        key.icon = if (isAdded) Glyph.CHECK else Glyph.PLUS
        key.fill = if (isAdded) P.fg else 0
        key.border = if (isAdded) P.fg else P.edge
        key.ink = if (isAdded) P.ground else P.fg
        key.contentDescription = kit.text(if (isAdded) R.string.web_added_station else R.string.web_add_station, hit.name)
        rearrange()
    }

    override fun placeKeys(w: Float, h: Float): Float {
        // Where words would leave too little for the name, the icon has to do. All cards of a list do the same.
        val hasWords = w - PAD - widest - 2 * GAP - 66 - PAD >= ROOM
        val wide = if (hasWords) key.wide(if (isAdded) added else add) else KEY
        if (!hasWords) key.text = ""
        key.at(w - PAD - wide, (h - KEY) / 2, wide, KEY)
        return w - PAD - wide
    }

    /** The width of a key with this word. */
    private fun Key.wide(word: String): Float {
        text = word
        return wide() + 44
    }

    private companion object {
        /** The least width for a name. */
        const val ROOM = 230f
    }
}

/** Stations that were found, in columns. [remove] takes one out of the station list again. */
class WebHits(private val library: Library, kit: Kit, private val remove: (Station) -> Unit) {
    /** The addresses of the web stations in the station list. */
    private var known: Set<String> = emptySet()
    private val onLibrary: (Library) -> Unit = { mark() }

    val view: Grid<WebHit, WebHitCard> = Grid(kit, 2, 12f, WebCard.HIGH, { WebHitCard(kit, ::tapped) }) { card, hit -> card.show(hit, known) }

    /** The first station that can be seen. */
    val first get() = view.firstVisiblePosition

    /** Shows [items] from the [first] on. If they are what is there already, the list stays as it is, and a rotary knob where it is. */
    fun show(items: List<WebHit>, first: Int) {
        if (items == view.items) return
        view.items = items
        view.goTo(first)
    }

    fun shown() {
        library.changes += onLibrary
        mark()
    }

    fun hidden() {
        library.changes -= onLibrary
    }

    fun isKnown(hit: WebHit) = hit.url in known

    private fun mark() {
        known = library.stations.filter { it.isWeb }.mapTo(HashSet()) { it.url }
        // The list itself did not change. If it was told so, a rotary knob would lose its place in it.
        for (i in 0 until view.childCount) (view.getChildAt(i) as WebHitCard).mark(known)
    }

    private fun tapped(hit: WebHit) {
        val mine = library.stations.find { it.isWeb && it.url == hit.url }
        if (mine != null) remove(mine) else library.add(hit.station())
    }
}
