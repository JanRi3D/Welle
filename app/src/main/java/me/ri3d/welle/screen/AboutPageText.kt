package me.ri3d.welle.screen

import android.view.FocusFinder
import android.view.KeyEvent
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Weight

/** A page to read, which one opens from the page about Welle. The button "Done" leads back there. */
abstract class AboutPageText(host: Host, title: Int, private val style: Style) : SettingsScreen(host, Page.ABOUT, host.kit.text(title)) {
    /** Titles of paragraphs are [size] large and [line] high, with a gap [below] them. [between] is the gap after a paragraph. */
    class Style(val size: Float, val line: Float, val below: Float, val between: Float)

    private val done = plainKey(text(R.string.app_done)) { host.back() }

    /** The text in front. */
    private val reading get() = body.getChildAt(body.childCount - 1) as Scroll

    init {
        val head = head(Board(kit), done.wide() + 72)
        head.add(done)
        // The button is a little lower than Home next to it.
        head.arranged { w, h -> done.at(0f, 2f, w, h - 4) }
        body.arranged { w, h -> for (i in 0 until childCount) getChildAt(i).at(0f, 0f, w, h) }
    }

    /** Puts a text on the page, in front of the one that is there. */
    protected fun lay(text: Column): Scroll {
        if (body.childCount > 0) reading.visibility = View.GONE
        val scroll = body.add(Scroll(kit, text, text::high))
        body.rearrange()
        return scroll
    }

    /** Takes the text in front away again. */
    protected fun lift() {
        body.removeView(reading)
        reading.visibility = View.VISIBLE
    }

    /** Columns of paragraphs, each with a title and a text. */
    protected fun Column.paragraphs(vararg columns: List<Pair<Int, Int>>) {
        val all = Columns(kit, columns.map(::column), if (narrow) 40f else 56f)
        part(all, high = all::high)
    }

    private fun column(paragraphs: List<Pair<Int, Int>>) = Column(kit).apply {
        for ((title, words) in paragraphs) {
            if (childCount == 0) title(text(title)) else title(text(title), style.between)
            words(text(words))
        }
    }

    /** [above] is the gap at the top of the page if nothing else is said. */
    protected fun Column.title(text: String, above: Float = 8f) {
        val label = Label(kit, style.size, Weight.SEMIBOLD, style.line, P.fg, maxLines = 2)
        label.text = text
        part(label, above, high = label::tall)
    }

    protected fun Column.words(text: String) = prose(text, style.below, line = 29f, color = Palette.PROSE)

    override fun focus() {
        done.requestFocus()
    }

    /**
     * Nothing in a text takes the focus, so a knob scrolls it from the button. After the end of the text it goes on to the
     * buttons there, if there are any, and from these back to the one at the top.
     */
    override fun key(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (!done.isFocused) return false
                if (!scroll(1)) reading.requestFocus()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> return if (done.isFocused) scroll(-1) else isAtTop(reading.findFocus()) && done.requestFocus()
        }
        return false
    }

    /** Goes on by half a page. False if there is no more text in that direction. */
    private fun scroll(way: Int): Boolean {
        if (!reading.canScrollVertically(way)) return false
        reading.smoothScrollBy(0, way * reading.height / 2)
        return true
    }

    private fun isAtTop(button: View?) = button != null && FocusFinder.getInstance().findNextFocus(reading, button, View.FOCUS_UP) == null
}
