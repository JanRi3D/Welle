package me.ri3d.welle.screen

import android.os.Build
import android.view.View
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight
import kotlin.math.floor

/**
 * What the scan and the questions after it have in common: the sky with a few large words, one or two
 * buttons under them, and a column with choices on the right.
 */
abstract class ScanFrame(host: Host) : Screen(host) {
    private val shape = Shape.of(host.width, host.height)

    /** Small displays have a scale of their own, as on the radio screen. */
    final override val kit = if (shape == Shape.COMPACT) host.kit.scaled(Shape.scale(host.width, host.height, 480f, 760f)) else host.kit
    protected val palette = host.palette
    protected val layout = ScanLayout(shape, host.width / kit.k, host.height / kit.k)

    protected val board = Board(kit).apply { fill = palette.ground }
    final override val view: View get() = board

    private val keys = layout.radio.keys
    private val main: Key
    private val beside: Key

    init {
        put(Board(kit), layout.radio.sky).fill = palette.sky
        main = put(Key(kit), keys.area).apply {
            iconSize = keys.playIcon * 1.08f
            stroke = 2.2f
            gap = keys.playGap
        }
        beside = put(Key(kit), layout.beside).apply {
            plate(palette.well, palette.edge, keys.radius)
            ink = palette.fg
            visibility = View.GONE
        }
    }

    protected fun text(id: Int, vararg args: Any) = kit.text(id, *args)

    protected fun <V : View> put(view: V, area: Area): V = board.add(view, area.x, area.y, area.w, area.h)

    override fun focus() {
        main.requestFocus()
    }

    /**
     * Sets the button that stands out. Without an [action] it is a card that only says what goes on. The
     * card can still have the focus of a knob, which is then on the button that comes after it.
     */
    protected fun offer(words: String, icon: Glyph? = null, action: (() -> Unit)?) {
        val active = action != null
        main.text = words
        main.icon = icon
        main.ink = if (active) palette.ink else palette.muted
        main.plate(if (active) palette.main else palette.well, if (active) 0 else palette.edge, keys.radius)
        main.onTap { action?.invoke() }
        main.isClickable = active
        placeMain()
    }

    /** Sets the button beside the main one, which makes room for it. */
    protected fun offerBeside(words: String, action: () -> Unit) {
        beside.text = words
        beside.fit(layout.besideText, layout.beside.w - keys.radius)
        beside.onTap(action)
        beside.visibility = View.VISIBLE
        placeMain()
    }

    /** Leaves the main button alone. */
    protected fun offerNothingBeside() {
        if (beside.isFocused) focus()
        beside.visibility = View.GONE
        placeMain()
    }

    private fun placeMain() {
        val area = keys.area
        val wide = if (beside.visibility == View.VISIBLE) layout.beside.x - keys.gap - area.x else area.w
        board.run { main.at(area.x, area.y, wide, area.h) }
        main.fit(if (main.isClickable) keys.playText else keys.playText * .83f, wide - 2 * keys.radius)
    }

    /** Sets the largest text that keeps its distance from the edges. */
    private fun Key.fit(largest: Float, room: Float) {
        textSize = largest
        val rest = if (icon == null) 0f else iconSize + gap
        textSize = largest * minOf(1f, (room - rest) / (wide() - rest))
    }

    /** A small title in the column on the right. */
    protected fun heading(area: Area, words: String): Label =
        put(Label(kit, layout.headingText, Weight.MEDIUM, area.h, palette.muted, least = layout.headingText * .8f), area).also { it.text = words }
}

/** A few large words with a text under them. They are as large as the space allows. */
class BigWords(private val board: Board, private val block: WordsBlock, palette: Palette) {
    private val title = board.add(Label(board.kit, block.size, Weight.SEMIBOLD, color = palette.fg, middle = true, spacing = -.01f, tabular = true))
    private val text = board.add(Label(board.kit, block.text, Weight.MEDIUM, block.line, palette.fg, maxLines = LINES, least = block.text * .8f))

    init {
        // Screen readers say the text when it changes, but not every percent.
        if (Build.VERSION.SDK_INT >= 19) text.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun show(words: String, under: String, largest: Float = block.size) {
        title.text = words
        text.text = under
        val area = block.area
        val high = text.linesFor(area.w) * block.line
        // How wide the words are for each unit of their size.
        title.size = 100f
        val wide = maxOf(words.length * block.letter, title.wide() / 100)
        val size = floor(minOf(largest, area.w / wide, (area.h - high - block.gap) / LINE))
        title.size = size
        title.line = size * 1.2f
        val top = area.bottom - high - block.gap - LINE * size
        board.run {
            // The view is higher than the line, so that nothing of the letters is cut off.
            title.at(area.x - .035f * size, top - (1.24f - LINE) / 2 * size, area.w + .035f * size, 1.24f * size)
            text.at(area.x, area.bottom - high, area.w, LINES * block.line)
        }
    }

    private companion object {
        const val LINE = 1.04f
        const val LINES = 4
    }
}

/** One of several choices: what it is called and what it means. The chosen one stands out. */
class ChoiceCard(kit: Kit, private val palette: Palette, private val style: ChoiceStyle, title: String, note: String, glyph: Glyph? = null) : Tap(kit) {
    private val icon = glyph?.let { add(Icon(kit, it, style.icon, palette.fg, 1.7f)) }
    private val title = add(Label(kit, style.title, Weight.SEMIBOLD, style.titleLine, least = style.title * .75f)).also { it.text = title }
    private val note = add(Label(kit, style.note, Weight.MEDIUM, style.noteLine, maxLines = 2, least = style.note * .8f)).also { it.text = note }

    var on = false
        set(value) {
            field = value
            show()
        }

    init {
        radius = style.radius
        contentDescription = "$title. $note"
        show()
    }

    private fun show() {
        isSelected = on
        fill = if (on) palette.fg else palette.well
        border = if (on) palette.fg else palette.edge
        title.color = if (on) palette.ground else palette.fg
        note.color = if (on) palette.ground else palette.muted
        icon?.color = title.color
    }

    override fun arrange(w: Float, h: Float) {
        val x = style.pad + if (icon == null) 0f else style.icon + style.iconGap
        val wide = w - x - style.pad
        val top = (h - style.titleLine - note.tall(wide)) / 2
        icon?.at(style.pad, (h - style.icon) / 2, style.icon, style.icon)
        title.at(x, top, wide, style.titleLine)
        note.at(x, top + style.titleLine, wide, 2 * style.noteLine)
    }
}
