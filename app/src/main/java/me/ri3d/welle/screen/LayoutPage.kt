package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Edges
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.data.Overlay
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Segments
import kotlin.reflect.KMutableProperty0

/** What the radio screen looks like: its presets, buttons and texts, and how much of the display it takes. */
class LayoutPage(host: Host) : SettingsScreen(host, Page.RADIO, host.kit.text(R.string.layout_title)) {
    private val prefs = app.prefs
    private lateinit var pages: Row
    private val overOthers: Segments = Segments(
        kit, listOf(text(R.string.layout_off), seconds(Overlay.SHORT), seconds(Overlay.LONG), text(R.string.layout_always)),
        prefs.overlay.ordinal, pad = 8f, least = 48f, pick = ::coverOthers,
    )
    private val permission = LayoutPageOverlay(prefs, MainLoop(), host::mayCover, host::askToCover) { hadPage ->
        overOthers.chosen = prefs.overlay.ordinal
        host.say(text(if (hadPage) R.string.layout_not_allowed else R.string.layout_cannot_allow))
    }
    private val follow: (String) -> Unit = { name -> if (name == Prefs::presetLayout.name || name == Prefs::pages.name) countHidden() }

    init {
        columns(
            Column(kit, 1.06f).apply {
                heading(text(R.string.layout_presets))
                part(cards()) { 3 * CARD + 2 * GAP + 14 }
                pages = stepper(
                    text(R.string.layout_pages), "", prefs::pages, text(R.string.layout_fewer_pages), text(R.string.layout_more_pages), Int::toString,
                ) { pages, by -> (pages + by).coerceIn(1, 5) }
            },
            Column(kit).apply {
                heading(text(R.string.layout_texts))
                close(R.string.layout_step, "", either(prefs::stepAll, R.string.layout_step_presets, R.string.layout_step_all, if (narrow) 10f else 11f))
                switch(text(R.string.layout_clock), "", prefs::clock, LOW)
                switch(text(R.string.layout_details), text(R.string.layout_details_note), prefs::details, LOW)
                close(R.string.layout_station_text, "", either(prefs::textAbove, R.string.layout_below, R.string.layout_above, 15f))
                close(R.string.layout_overlay, text(R.string.layout_overlay_note), overOthers, 100f)
            },
            Column(kit, .86f).apply {
                heading(text(R.string.layout_edges))
                options(prefs::edges, listOf(
                    Triple(text(R.string.layout_notch), "", Edges.NOTCH),
                    Triple(text(R.string.layout_no_status), "", Edges.HIDE_STATUS),
                    Triple(text(R.string.layout_full), text(R.string.layout_full_note), Edges.FULL),
                    Triple(text(R.string.layout_all_bars), "", Edges.SHOW_ALL),
                ))
            },
        )
        countHidden()
    }

    private fun cards() = Board(kit).apply {
        val cards = PresetLayout.entries.zip(kit.texts(R.array.layout_shapes)) { layout, name -> add(LayoutPageCard(kit, layout, name)) }
        fun show() = cards.forEach { it.chosen = it.layout == prefs.presetLayout }
        for (card in cards) card.onTap {
            prefs.presetLayout = card.layout
            show()
        }
        show()
        arranged { w, _ ->
            val wide = (w - GAP) / 2
            cards.forEachIndexed { i, card -> card.at(i % 2 * (wide + GAP), i / 2 * (CARD + GAP), wide, CARD) }
        }
    }

    private fun seconds(overlay: Overlay) = text(R.string.layout_seconds, overlay.seconds)

    private fun either(value: KMutableProperty0<Boolean>, no: Int, yes: Int, pad: Float) =
        Segments(kit, listOf(text(no), text(yes)), if (value.get()) 1 else 0, pad = pad) { value.set(it == 1) }

    /** Five rows have to fit in this column, so those with choices stand a little closer than elsewhere. */
    private fun Column.close(title: Int, note: String, control: Segments, most: Float = LOW) {
        val row = Row(kit, text(title), note, control, control.wide, control.tall)
        part(row, most = most) { row.high(it) - 2 }
    }

    /** With fewer pages, presets may lose their place on the radio screen. */
    private fun countHidden() {
        val hidden = app.library.presets.drop(prefs.slots).count { it != null }
        pages.hint = if (hidden == 0) "" else kit.count(R.plurals.layout_hidden, hidden, hidden)
        pages.refit()
    }

    override fun shown() {
        prefs.changes += follow
        permission.check()
    }

    override fun hidden() {
        prefs.changes -= follow
        permission.stop()
    }

    // Over other apps

    private fun coverOthers(choice: Int) = permission.choose(Overlay.entries[choice])

    private companion object {
        const val CARD = 140f
        const val GAP = 12f
        const val LOW = 90f
    }
}
