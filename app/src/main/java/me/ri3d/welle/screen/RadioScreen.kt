package me.ri3d.welle.screen

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.radio.Notice
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen

/** The first screen: the station that plays, or a message when there is none. */
class RadioScreen(host: Host, private val place: Place.Radio) : Screen(host) {
    private val radio = app.radio
    private val prefs = app.prefs
    private val shape = Shape.of(host.width, host.height)

    /** Small displays have a scale of their own, with larger letters and buttons. */
    override val kit = if (shape == Shape.COMPACT) host.kit.scaled(Shape.scale(host.width, host.height, 480f, 760f)) else host.kit

    private val frame = Board(kit).apply { arranged { w, h -> part?.board?.at(0f, 0f, w, h) } }
    override val view get() = frame

    private var part: RadioPart? = null
    private var notice: Notice? = null
    private var stationId = ""
    private var visible = false

    private val onState: (RadioState) -> Unit = { show() }
    private val onLibrary: (Library) -> Unit = { show() }
    private val clock = object : Runnable {
        override fun run() {
            part?.showTime()
            // Often enough to follow when the device sets its clock.
            frame.postDelayed(this, minOf(CLOCK_MS, 60_050 - app.now() % 60_000))
        }
    }

    override fun shown() {
        visible = true
        radio.changes += onState
        app.library.changes += onLibrary
        show()
        clock.run()
        part?.awake(true)
    }

    override fun hidden() {
        visible = false
        radio.changes -= onState
        app.library.changes -= onLibrary
        frame.removeCallbacks(clock)
        part?.awake(false)
    }

    override fun focus() {
        part?.focus()
    }

    private fun show() {
        val state = radio.state
        val stations = app.library.stations
        if (state.tuner == TunerState.READY || state.tuner == TunerState.STARTING) place.web = false
        val now = Notice.of(state, stations.any { !it.isWeb }, stations.any { it.isWeb }, place.web)
        // The page of presets follows the station, but not while the listener is leafing through them.
        val id = state.station?.id.orEmpty()
        if (id != stationId || place.page < 0) {
            stationId = id
            val slot = app.library.slotOf(id)
            if (slot >= 0) place.page = slot / prefs.presetLayout.perPage else if (place.page < 0) place.page = 0
        }
        val old = part
        if (old == null || now != notice) {
            notice = now
            part = build(now)
        }
        part?.show(state)
    }

    private fun build(notice: Notice?): RadioPart {
        // A message needs the place on the right for its cards.
        val presets = if (notice != null && prefs.presetLayout == PresetLayout.SIDE) PresetLayout.SIX else prefs.presetLayout
        val layout = RadioLayout.of(shape, host.width / kit.k, host.height / kit.k, presets, prefs.pages)
        val part = if (notice == null) StationPart(host, kit, layout, place) else NoticePart(host, kit, layout, place, notice)
        frame.removeAllViews()
        frame.add(part.board)
        frame.rearrange()
        part.showTime()
        part.awake(visible)
        return part
    }

    private companion object {
        const val CLOCK_MS = 5_000L
    }
}
