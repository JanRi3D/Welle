package me.ri3d.welle.screen

import android.graphics.Paint
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Group
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Tile
import me.ri3d.welle.ui.Weight
import kotlin.math.floor

/** One preset: the logo and the name of its station, or an invitation to save one. */
class PresetCard(kit: Kit, private val palette: Palette, private val style: PresetStyle) : Tap(kit) {
    private val tile = add(Tile(kit, style.tileRadius, style.letters))
    private val name = add(Label(kit, 30f, Weight.SEMIBOLD, align = if (style.stacked) Align.CENTER else Align.START, maxLines = 2, middle = true))
    private val hint = add(Label(kit, maxOf(style.hint, 10f), color = palette.muted, align = Align.CENTER, maxLines = 2, middle = true))
    private val measure = Paint().apply {
        typeface = kit.font(Weight.SEMIBOLD)
        textSize = 100f
    }
    private var shown: Pair<Station?, Boolean>? = null

    init {
        radius = style.radius
        hint.text = if (style.hint > 0) kit.text(R.string.radio_hold) else ""
    }

    fun show(station: Station?, selected: Boolean) {
        if (shown == station to selected) return
        shown = station to selected
        fill = if (selected) palette.fg else palette.well
        isSelected = selected
        tile.station = station
        tile.visibility = if (station != null) View.VISIBLE else View.GONE
        hint.visibility = if (station == null) View.VISIBLE else View.GONE
        name.visibility = if (station != null && style.name > 0) View.VISIBLE else View.GONE
        name.color = if (selected) palette.ground else palette.fg
        if (station != null) setName(station.name)
        contentDescription = station?.name ?: kit.text(R.string.radio_hold)
    }

    private fun setName(text: String) {
        name.text = text
        val word = text.split(' ', '-').maxByOrNull { it.length }.orEmpty()
        val one = style.room / wide(text)
        // A row has two lines, so its longest word decides. Above each other, one line is better while it can be read.
        val size = when {
            !style.stacked -> style.room / maxOf(word.length * .5f, wide(word))
            one >= style.name * READABLE -> one
            else -> minOf(style.name * READABLE, style.room / wide(word))
        }
        name.size = floor(size.coerceIn(style.name * LEAST, style.name))
        name.line = name.size * LINE
    }

    /** The width of a text, as a multiple of its size. */
    private fun wide(text: String) = measure.measureText(text) / 100

    override fun arrange(w: Float, h: Float) {
        hint.at(style.pad, 0f, w - 2 * style.pad, h)
        if (!style.stacked) {
            tile.at(style.pad, (h - style.tile) / 2, style.tile, style.tile)
            val x = style.pad + style.tile + style.gap
            name.at(x, 0f, w - x - style.pad / 2, h)
            return
        }
        if (style.name == 0f) return tile.at((w - style.tile) / 2, (h - style.tile) / 2, style.tile, style.tile)
        // The same for every name, so that all logos stand at one height. Two small lines fit in there, too.
        val text = style.name * LINE
        val top = (h - style.tile - style.gap - text) / 2
        tile.at((w - style.tile) / 2, top, style.tile, style.tile)
        // Letters reach a little beyond their line.
        name.at(1f, top + style.tile + style.gap - 4, w - 2, text + 8)
    }

    private companion object {
        const val LINE = 1.12f
        const val READABLE = .69f

        /** Small, but better than "Deutschlandf-unk". */
        const val LEAST = .45f
    }
}

/** The presets of one page and the button for the next one. */
class PresetBar(
    private val host: Host,
    private val kit: Kit,
    private val palette: Palette,
    private val board: Board,
    private val block: PresetBlock,
    private val style: SheetStyle,
    private val place: Place.Radio,
    /** False while the screen shows a message: no preset is the one that plays then. */
    private val playing: Boolean,
) {
    private val radio = host.app.radio
    private val library = host.app.library
    private val pages = host.app.prefs.pages
    private val perPage = block.cards.size
    private val cards = block.cards.mapIndexed { i, area ->
        board.add(PresetCard(kit, palette, block.style), area.x, area.y, area.w, area.h).apply {
            onTap { tapped(slot(i)) }
            onHold { held(slot(i)) }
        }
    }
    private val turn = if (pages < 2) null else board.add(Key(kit), block.turn.x, block.turn.y, block.turn.w, block.turn.h).apply {
        radius = 22f
        ink = palette.fg
        textSize = block.turnText
        tail = Glyph.CHEVRON
        tailSize = block.turnIcon
        contentDescription = kit.text(R.string.radio_more)
        onTap {
            place.page = (page() + 1) % pages
            show(radio.state)
        }
    }

    private fun page() = place.page.coerceIn(0, pages - 1)
    private fun slot(card: Int) = page() * perPage + card

    fun show(state: RadioState) {
        val presets = library.presets
        cards.forEachIndexed { i, card ->
            val id = presets.getOrNull(slot(i))
            card.show(library[id], playing && id != null && id == state.station?.id)
        }
        turn?.text = "${page() + 1}/$pages"
    }

    private fun tapped(slot: Int) {
        library[library.presets.getOrNull(slot)]?.let(radio::play)
    }

    private fun held(slot: Int) {
        val now = radio.state.station ?: return
        val there = library[library.presets.getOrNull(slot)]
        when {
            there == null -> library.setPreset(slot, now.id)
            there.id == now.id -> askMine(now, slot)
            else -> askTaken(slot, there, now)
        }
    }

    /** The star: saves the station that plays, or asks what to do with it if it is saved already. */
    fun star() {
        val now = radio.state.station ?: return
        val mine = library.slotOf(now.id)
        val free = library.freeSlot(host.app.prefs.slots)
        when {
            mine >= 0 -> askMine(now, mine)
            free >= 0 -> {
                library.setPreset(free, now.id)
                place.page = free / perPage
                show(radio.state)
            }
            else -> library[library.presets[slot(0)]]?.let { askTaken(slot(0), it, now) }
        }
    }

    private fun askTaken(slot: Int, there: Station, now: Station) = ask(kit.text(R.string.radio_preset_taken, slot + 1, there.name)) {
        prose(kit.text(R.string.radio_replace, now.name), if (style.wide > 700) 12f else 10f, style.text, style.textLine)
        keys(
            Triple(kit.text(R.string.radio_save_here), Sheet.Style.STRONG) { library.setPreset(slot, now.id) },
            Triple(kit.text(R.string.radio_clear), Sheet.Style.DANGER) { library.clearSlot(slot) },
        )
    }

    private fun askMine(now: Station, slot: Int) = ask(kit.text(R.string.radio_is_preset, now.name, slot + 1)) {
        keys(
            Triple(kit.text(R.string.radio_order), Sheet.Style.STRONG) { host.go(Place.Stations(Group.Presets, edit = true)) },
            Triple(kit.text(R.string.radio_remove), Sheet.Style.DANGER) { library.clearSlot(slot) },
        )
    }

    private fun ask(title: String, fill: Sheet.() -> Unit) = host.show(
        Sheet(kit, style.wide, style.top, style.side, style.bottom).title(title, style.title, style.titleLine).apply(fill),
    )

    private fun Sheet.keys(vararg keys: Triple<String, Sheet.Style, () -> Unit>) {
        val all = keys.map { (text, look, action) ->
            Triple(text, look) {
                host.hideSheet()
                action()
            }
        } + Triple(kit.text(R.string.radio_cancel), Sheet.Style.PLAIN) { host.hideSheet() }
        buttons(*all.toTypedArray(), high = style.key, size = style.keyText, above = style.above, gap = style.gap)
    }
}
