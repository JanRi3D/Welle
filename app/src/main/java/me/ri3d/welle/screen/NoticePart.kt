package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.radio.Notice
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Switch
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.WebTab
import me.ri3d.welle.ui.Weight

/** What stands in place of a station while there is none to play: what is missing, and what to do about it. */
class NoticePart(host: Host, kit: Kit, layout: RadioLayout, private val place: Place.Radio, notice: Notice) : RadioPart(host, kit, layout, place, playing = false) {
    private class Words(val title: Int, val text: Int, val state: Int, val key: Int = 0, val icon: Glyph = Glyph.AGAIN)

    private val sizes = when (layout.shape) {
        Shape.WIDE -> Sizes(136f, 28f, 24f, 22f, 40f, 32f, 40f, 24f, 31f)
        Shape.SQUARE -> Sizes(112f, 20f, 18f, 22f, 36f, 27f, 34f, 20f, 26f)
        Shape.COMPACT -> Sizes(66f, 14f, 12f, 16f, 27f, 19f, 24f, 14f, 18f)
    }

    private class Sizes(
        val name: Float, val pad: Float, val gap: Float, val radius: Float, val icon: Float,
        val title: Float, val titleLine: Float, val text: Float, val textLine: Float,
    )

    private val words = when (notice) {
        Notice.NO_STATIONS -> Words(R.string.notice_no_stations, R.string.notice_no_stations_text, R.string.notice_no_stations_state, R.string.notice_no_stations_key, Glyph.SEARCH)
        Notice.NO_ADAPTER -> Words(R.string.notice_no_adapter, R.string.notice_no_adapter_text, R.string.notice_no_tuner_state, R.string.notice_search_again)
        Notice.SEARCH_OFF -> Words(R.string.notice_search_off, R.string.notice_search_off_text, R.string.notice_no_tuner_state, R.string.notice_search_off_key)
        Notice.ALLOW_USB -> Words(R.string.notice_allow, R.string.notice_allow_text, R.string.notice_allow_state, R.string.notice_search_again)
        Notice.USB_DENIED -> Words(R.string.notice_denied, R.string.notice_denied_text, R.string.notice_denied_state, R.string.notice_search_again)
        Notice.UNSUPPORTED -> Words(R.string.notice_unsupported, R.string.notice_unsupported_text, R.string.notice_unsupported_state, R.string.notice_search_again)
        Notice.STARTING -> Words(R.string.notice_starting, R.string.notice_starting_text, R.string.notice_starting_state)
        Notice.UNPLUGGED -> Words(R.string.notice_unplugged, R.string.notice_unplugged_text, R.string.notice_no_tuner_state, R.string.notice_search_again)
        Notice.NO_WEB -> Words(R.string.notice_no_web, R.string.notice_no_web_text, R.string.notice_no_web_state, R.string.notice_no_web_key, Glyph.SEARCH)
    }

    init {
        header.show(null, "", kit.text(words.state))
        addName(words)
        if (notice != Notice.NO_WEB) layout.dial.let {
            board.add(Dial(kit, palette, it, labelled = false), it.area.x, it.area.y + layout.dialDrop, it.area.w, it.area.h).marks = marks()
        }
        addCards(notice)
    }

    private val key = addKey(words) {
        when (notice) {
            Notice.NO_STATIONS -> host.go(Place.Scan())
            Notice.NO_WEB -> host.go(Place.Web())
            else -> app.radio.search()
        }
    }

    override fun focus() {
        key.requestFocus()
    }

    private fun addName(words: Words) {
        val block = layout.name
        val text = Label(kit, block.text, Weight.MEDIUM, block.line, palette.fg, maxLines = 3, least = block.text * .8f).also { it.text = kit.text(words.text) }
        val high = text.linesFor(block.area.w) * block.line
        val title = Label(kit, 1f, Weight.SEMIBOLD, color = palette.fg, middle = true, spacing = -.01f).also { it.text = kit.text(words.title) }
        title.size = 100f
        val wide = maxOf(title.text.length * .52f, title.wide() / 100)
        val size = kotlin.math.floor(minOf(sizes.name, block.area.w / wide, (block.area.h + 4 - high) / 1.04f))
        title.size = size
        title.line = size * 1.2f
        val bottom = block.area.bottom - 2
        board.add(text, block.area.x, bottom - high, block.area.w, high + block.line)
        // The view is higher than the line, so that nothing of the letters is cut off.
        board.add(title, block.area.x - .035f * size, bottom - high - 2 - 1.14f * size, block.area.w + .035f * size, 1.24f * size)
    }

    private fun addKey(words: Words, action: () -> Unit): View {
        val area = layout.keys.area
        if (words.key == 0) {
            // Nothing to do but wait.
            val moment = board.add(Board(kit), area.x, area.y, area.w, area.h).apply {
                fill = palette.well
                border = palette.edge
                radius = layout.keys.radius
            }
            val label = Label(kit, layout.keys.playText * .83f, Weight.SEMIBOLD, color = palette.muted, align = Align.CENTER, middle = true)
            label.text = kit.text(R.string.notice_moment)
            moment.add(label, 0f, 0f, area.w, area.h)
            return moment
        }
        return board.add(Key(kit), area.x, area.y, area.w, area.h).apply {
            plate(palette.main, 0, layout.keys.radius)
            ink = palette.ink
            icon = words.icon
            iconSize = layout.keys.playIcon * 1.04f
            stroke = 2.2f
            text = kit.text(words.key)
            textSize = layout.keys.playText
            gap = layout.keys.playGap * 1.08f
            onTap(action)
        }
    }

    private fun addCards(notice: Notice) {
        val web = Card(Glyph.GLOBE, R.string.notice_web_card, R.string.notice_web_card_text) { webRadio() }
        val cards = when (notice) {
            Notice.NO_STATIONS -> listOf(
                web,
                Card(Glyph.ANTENNA, R.string.notice_antenna_card, R.string.notice_antenna_card_text, null),
                Card(Glyph.AGAIN, R.string.notice_backup_card, R.string.notice_backup_card_text) { host.go(Place.Settings(Page.BACKUP)) },
            )
            Notice.NO_WEB -> listOf(
                Card(Glyph.FILE, R.string.notice_playlist_card, R.string.notice_playlist_card_text) { host.go(Place.Web(WebTab.PLAYLIST)) },
                Card(Glyph.PLUS, R.string.notice_add_card, R.string.notice_add_card_text) { host.go(Place.Web(WebTab.BY_HAND)) },
            )
            else -> listOf(web, LookCard())
        }
        // The cards take the place of the picture and of the card under it.
        val top = layout.picture.area
        val bottom = layout.reception?.area?.bottom ?: top.bottom
        val gap = if (layout.shape == Shape.COMPACT) 8f else 12f
        val high = minOf(if (layout.shape == Shape.WIDE) 122f else 130f, (bottom - top.y - 2 * gap) / 3)
        cards.forEachIndexed { i, card -> board.add(card, top.x, top.y + i * (high + gap), top.w, high) }
    }

    /** Plays web radio if there is some, or offers to find some. */
    private fun webRadio() {
        place.web = true
        val station = app.library.run { presets.firstNotNullOfOrNull { id -> get(id)?.takeIf { it.isWeb } } ?: stations.find { it.isWeb } }
        if (station != null) app.radio.play(station) else host.go(Place.Web())
    }

    override fun show(state: RadioState) {
        presets?.show(state)
    }

    private open inner class Card(icon: Glyph, title: Int, text: Int, action: (() -> Unit)?) : Tap(kit) {
        private val icon = add(Icon(kit, icon, sizes.icon, palette.fg, 1.7f))
        private val title = add(Label(kit, sizes.title, Weight.SEMIBOLD, sizes.titleLine, palette.fg, least = sizes.title * .7f))
        protected val text = add(Label(kit, sizes.text, Weight.MEDIUM, sizes.textLine, palette.muted, least = sizes.text * .75f))
        protected open val rest get() = 0f

        init {
            plate(palette.well, palette.edge, sizes.radius)
            this.title.text = kit.text(title)
            this.text.text = kit.text(text)
            if (action != null) onTap(action) else {
                isClickable = false
                isFocusable = false
            }
        }

        override fun arrange(w: Float, h: Float) {
            val x = sizes.pad + sizes.icon + sizes.gap + 2
            val top = (h - sizes.titleLine - sizes.textLine) / 2
            icon.at(sizes.pad + 2, (h - sizes.icon) / 2, sizes.icon, sizes.icon)
            title.at(x, top, w - x - sizes.pad - rest, sizes.titleLine)
            text.at(x, top + sizes.titleLine, w - x - sizes.pad - rest, sizes.textLine)
        }
    }

    /** Whether the adapter is looked for when Welle starts. */
    private inner class LookCard : Card(Glyph.USB, R.string.notice_look_card, R.string.notice_look_card_on, null) {
        private val scale = sizes.icon / 40
        private val switch = add(Switch(kit, prefs.searchAtStart, palette))
        override val rest get() = Switch.WIDTH * scale + sizes.gap

        init {
            isClickable = true
            isFocusable = true
            onTap {
                prefs.searchAtStart = !prefs.searchAtStart
                update()
            }
            update()
        }

        private fun update() {
            switch.on = prefs.searchAtStart
            text.text = kit.text(if (prefs.searchAtStart) R.string.notice_look_card_on else R.string.notice_look_card_off)
        }

        override fun arrange(w: Float, h: Float) {
            super.arrange(w, h)
            val wide = Switch.WIDTH * scale
            val high = Switch.HEIGHT * scale
            switch.at(w - sizes.pad - 2 - wide, (h - high) / 2, wide, high)
        }
    }
}
