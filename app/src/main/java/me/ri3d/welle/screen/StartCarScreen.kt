package me.ri3d.welle.screen

import android.os.Build
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight

/** The two questions after the first scan: whether Welle starts with the car, and how to tell that to Android. */
class StartCarScreen(host: Host, private val place: Place.StartCar) : ScanFrame(host) {
    private val prefs = app.prefs
    private val words = BigWords(board, layout.question, palette)
    private val header = put(Header(kit, palette, layout.radio), layout.radio.header)
    private val clock = object : Runnable {
        override fun run() {
            header.showTime(prefs.clock, app.now())
            // Often enough to follow when the device sets its clock.
            board.postDelayed(this, minOf(5_000L, 60_050 - app.now() % 60_000))
        }
    }

    /** Only there as long as Android would not let Welle show itself at the start. */
    private var allow: ChoiceCard? = null

    init {
        if (place.unplug) askToUnplug() else askToStart()
    }

    override fun shown() {
        clock.run()
        allow?.visibility = if (host.mayComeUp()) View.GONE else View.VISIBLE
    }

    override fun hidden() {
        board.removeCallbacks(clock)
    }

    private fun askToStart() {
        words.show(text(R.string.start_title), text(R.string.start_text))
        offer(text(R.string.start_yes)) {
            prefs.startWithCar = true
            host.swap(Place.StartCar(unplug = true))
        }
        offerBeside(text(R.string.start_no)) {
            prefs.startWithCar = false
            finish()
        }
        heading(layout.heading, text(R.string.start_when))
        val show = ChoiceCard(kit, palette, layout.choice, text(R.string.start_show), text(R.string.start_show_note), Glyph.PICTURE)
        val play = ChoiceCard(kit, palette, layout.choice, text(R.string.start_play), text(R.string.start_play_note), Glyph.SCAN)
        fun mark() {
            show.on = prefs.showAtStart
            play.on = !prefs.showAtStart
        }
        put(show, layout.choices[0]).onTap {
            prefs.showAtStart = true
            mark()
        }
        put(play, layout.choices[1]).onTap {
            prefs.showAtStart = false
            mark()
        }
        mark()
    }

    private fun askToUnplug() {
        val tick = text(if (Build.VERSION.SDK_INT >= 28) R.string.start_tick_always else R.string.start_tick_default)
        words.show(text(R.string.start_plug), text(R.string.start_plug_text, tick))
        offer(text(R.string.app_done), action = ::finish)
        heading(layout.heading, text(R.string.start_tick))
        put(tickCard(tick), layout.choices[0])
        if (!prefs.showAtStart) return
        allow = ChoiceCard(kit, palette, layout.choice, text(R.string.general_allow), text(R.string.general_allow_note), Glyph.PICTURE).also {
            put(it, layout.choices[1]).onTap { if (!host.askToCover()) host.say(text(R.string.general_cannot_allow)) }
        }
    }

    /** The line with the box to tick, as it looks in the question of Android. */
    private fun tickCard(words: String) = Board(kit).apply {
        val style = layout.choice
        fill = palette.well
        border = palette.edge
        radius = style.radius
        val side = style.icon * 1.2f
        val box = add(Board(kit)).apply {
            fill = palette.fg
            radius = side / 4
            add(Icon(kit, Glyph.CHECK, side * 34 / 48, palette.ground, 3f), 0f, 0f, side, side)
        }
        val label = add(Label(kit, style.title, Weight.SEMIBOLD, style.titleLine, palette.fg, maxLines = 2, middle = true)).also { it.text = words }
        arranged { w, h ->
            val x = style.pad + side + style.iconGap
            box.at(style.pad, (h - side) / 2, side, side)
            label.at(x, 0f, w - x - style.pad, h)
        }
    }

    private fun finish() {
        prefs.welcomed = true
        host.radio()
    }

    /** Going back from the first question decides nothing, so it comes again after the next scan. */
    override fun back(): Boolean {
        if (place.unplug) host.swap(Place.StartCar()) else host.radio()
        return true
    }
}
