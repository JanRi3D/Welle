package me.ri3d.welle.screen

import android.graphics.Paint
import android.text.format.DateFormat
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Band
import me.ri3d.welle.look.Palette
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.key
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.floor

/** What the radio and the messages in its place have in common: the sky, the clock, the navigation and the presets. */
abstract class RadioPart(protected val host: Host, protected val kit: Kit, protected val layout: RadioLayout, private val place: Place.Radio, playing: Boolean) {
    protected val app = host.app
    protected val prefs = app.prefs
    protected val palette = host.palette
    protected val header = Header(kit, palette, layout)

    val board = Board(kit).apply {
        fill = palette.ground
        val sky = layout.sky
        add(Board(kit).apply { fill = palette.sky }, sky.x, sky.y, sky.w, sky.h)
        layout.presets?.footer?.let { add(Board(kit).apply { fill = palette.line }, it.x, it.y, it.w, 1f) }
        layout.header.let { add(header, it.x, it.y, it.w, it.h) }
    }

    protected val presets = layout.presets?.let { PresetBar(host, kit, palette, board, it, layout.sheet, place, playing) }

    init {
        addNavigation()
    }

    private fun addNavigation() {
        val nav = layout.nav
        val each = (nav.area.w - 2 * nav.gap) / 3
        listOf(
            Triple(Glyph.LIST, R.string.radio_stations) { host.go(Place.Stations()) },
            Triple(Glyph.GEAR, R.string.radio_settings) { host.go(Place.Settings()) },
            Triple(Glyph.HOME, R.string.radio_home) { host.home() },
        ).forEachIndexed { i, (glyph, name, action) ->
            board.add(iconKey(nav, glyph, kit.text(name), action), nav.area.x + i * (each + nav.gap), nav.area.y, each, nav.area.h)
        }
    }

    /** A button with an icon above a word, or with the icon alone if there is no room for words. */
    protected fun iconKey(style: IconKeys, glyph: Glyph, name: String, action: () -> Unit): Key =
        kit.key(palette, style.radius, action).apply {
            icon = glyph
            iconSize = style.icon
            stacked = true
            contentDescription = name
            if (style.text > 0) {
                text = name
                textSize = style.text
            }
        }

    /** The places on the dial that carry one of the listener's stations. */
    protected fun marks(): Set<Int> = app.library.stations.flatMapTo(HashSet()) { station -> station.spots.map { Band.place(it.khz) } } - -1

    fun showTime() = header.showTime(prefs.clock, app.now())

    abstract fun show(state: RadioState)

    /** Gives the focus to the most important button. */
    abstract fun focus()

    /** The part can be seen, or it no longer can. */
    open fun awake(awake: Boolean) = Unit
}

/** The clock, and beside it what there is to say about the reception. */
class Header(kit: Kit, palette: Palette, layout: RadioLayout) : Board(kit) {
    private val clock = add(Label(kit, layout.clock, Weight.SEMIBOLD, color = palette.fg, middle = true, tabular = true))
    private val bars = add(SignalBars(kit, palette, 34f))
    private val globe = add(Icon(kit, Glyph.GLOBE, 32f, palette.fg))
    private val net = add(Label(kit, 26f, color = palette.fg, middle = true))
    private val note = add(Label(kit, layout.clock * .59f, color = palette.muted, middle = true))
    private val gap = if (layout.shape == Shape.COMPACT) 10f else 20f
    private var shown = Triple(true, "", "")

    init {
        show(null, "", "")
    }

    fun showTime(on: Boolean, now: Long) {
        val pattern = if (DateFormat.is24HourFormat(kit.context)) "HH:mm" else "h:mm"
        val time = if (on) SimpleDateFormat(pattern, kit.locale).format(Date(now)) else ""
        if (clock.text == time) return
        clock.text = time
        rearrange()
    }

    /** [level] is null without DAB reception to speak of; [online] is empty unless the sound comes from the internet. */
    fun show(level: Int?, online: String, details: String) {
        if (level != null) bars.level = level
        val next = Triple(level != null, online, details)
        if (next == shown) return
        shown = next
        bars.visibility = if (level != null) View.VISIBLE else View.GONE
        globe.visibility = if (online.isNotEmpty()) View.VISIBLE else View.GONE
        net.text = online
        note.text = details
        rearrange()
    }

    override fun arrange(w: Float, h: Float) {
        var x = 0f
        fun put(view: View, wide: Float, space: Float = gap) {
            if (view.visibility == View.GONE || wide == 0f) return view.at(0f, 0f, 0f, h)
            view.at(x, 0f, minOf(wide + 1, maxOf(0f, w - x)), h)
            x += wide + space
        }
        put(clock, clock.wide())
        put(bars, 34f)
        put(globe, 32f, 12f)
        put(net, net.wide())
        put(note, note.wide())
    }
}

/** The large name of the station with the text under or above it. */
class NameLines(private val board: Board, private val block: NameBlock, palette: Palette, private val textAbove: Boolean) {
    private val kit = board.kit
    private val name = board.add(Label(kit, block.size, Weight.SEMIBOLD, color = palette.fg, middle = true, spacing = TIGHT))
    private val text = board.add(Label(kit, block.text, Weight.MEDIUM, block.line, palette.fg, maxLines = block.lines))
    private val measure = Paint().apply {
        typeface = kit.font(Weight.SEMIBOLD)
        textSize = 100f
    }
    private var shown: Triple<String, String, Boolean>? = null

    fun hide() {
        shown = null
        name.visibility = View.GONE
        text.visibility = View.GONE
    }

    /** [alone]: nothing stands in the corner, so the name may be as large as it can. */
    fun show(title: String, words: String, alone: Boolean) {
        val next = Triple(title, words, alone)
        if (next == shown) return
        shown = next
        name.visibility = View.VISIBLE
        text.visibility = View.VISIBLE
        name.text = title
        text.text = words
        val area = block.area
        val lines = text.linesFor(area.w)
        // How wide the name is for each unit of its size. Few letters get no larger than their number suggests.
        val wide = maxOf(title.length * PER_LETTER, measure.measureText(title) / 100 + title.length * TIGHT)
        val limit = if (alone) block.size else maxOf(block.beside / wide, (block.room - block.line * lines) / LINE)
        val size = floor(minOf(block.size, area.w / wide, limit)).coerceAtLeast(block.text * 1.2f)
        name.size = size
        name.line = size * 1.2f
        val textHigh = lines * block.line
        val gap = if (lines == 0) 0f else block.gap
        val nameTop = if (textAbove) area.bottom - LINE * size else area.bottom - textHigh - gap - LINE * size
        board.run {
            // The view is higher than the line, so that nothing of the letters is cut off.
            name.at(area.x - .035f * size, nameTop - (1.24f - LINE) / 2 * size, area.w + .035f * size, 1.24f * size)
            text.at(area.x, if (textAbove) nameTop - gap - textHigh else area.bottom - textHigh, area.w, block.line * block.lines)
        }
    }

    private companion object {
        const val TIGHT = -.01f
        const val PER_LETTER = .545f
        const val LINE = 1.04f
    }
}
