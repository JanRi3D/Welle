package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.Status
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.key

/** The radio while there is a station to show. */
class StationPart(host: Host, kit: Kit, layout: RadioLayout, place: Place.Radio) : RadioPart(host, kit, layout, place, playing = true) {
    private val radio = app.radio
    private val library = app.library

    /** The stations that the dial has marks for. */
    private var marked: List<Station>? = null

    private val low = NameLines(board, layout.name, palette, prefs.textAbove)
    private val tall = NameLines(board, layout.tallName, palette, prefs.textAbove)

    private val dial = layout.dial.let {
        val drop = if (prefs.details) 0f else layout.dialDrop
        board.add(Dial(kit, palette, it, labelled = prefs.details && it.label > 0), it.area.x, it.area.y + drop, it.area.w, it.area.h)
    }
    private val ruler = if (prefs.goBack == 0) null else layout.ruler.let {
        board.add(Ruler(kit, palette, it, prefs.goBack * 60), it.area.x, it.area.y, it.area.w, it.area.h)
    }

    private val previous = playKey(Glyph.PREVIOUS, layout.keys.icon, radio::previous)
    private val back = playKey(Glyph.BACK_30, layout.keys.backIcon, radio::back).apply { contentDescription = kit.text(R.string.radio_back) }
    private val next = playKey(Glyph.NEXT, layout.keys.icon, radio::next)
    private val live = playKey(null, 0f, radio::live).apply {
        text = kit.text(R.string.radio_live)
        textSize = layout.keys.liveText
    }
    private val main = mainKey().apply { onTap(radio::toggle) }
    private val skip = mainKey().apply {
        icon = Glyph.NEXT
        text = kit.text(R.string.radio_skip)
        onTap(radio::skipTraffic)
    }

    private val star = iconKey(layout.corner, Glyph.STAR, "") { presets?.star() ?: saveOrOpen() }.also(board::add)
    private val keep = iconKey(layout.corner, Glyph.KEEP_SONG, "", ::keepSong).also(board::add)

    private val picture = layout.picture.let { board.add(PictureView(kit, palette, it, app), it.area.x, it.area.y, it.area.w, it.area.h) }
    private val reception = layout.reception?.let { board.add(Reception(kit, it), it.area.x, it.area.y, it.area.w, it.area.h) }

    override fun awake(awake: Boolean) {
        picture.awake = awake
    }

    override fun focus() {
        (if (skip.visibility == View.VISIBLE) skip else main).requestFocus()
    }

    override fun show(state: RadioState) {
        val station = state.station ?: return
        val traffic = state.traffic
        val web = station.isWeb
        val behind = traffic == null && ruler != null && state.fromMemory

        dial.visibility = if (!web && !behind) View.VISIBLE else View.GONE
        if (library.stations !== marked) {
            marked = library.stations
            dial.marks = marks()
        }
        dial.place = state.spot?.let { Band.place(it.khz) } ?: station.spots.firstOrNull()?.let { Band.place(it.khz) } ?: -1
        dial.quiet = state.online || state.status in SILENT
        ruler?.visibility = if (behind) View.VISIBLE else View.GONE
        ruler?.behind = state.behind
        ruler?.kept = state.kept

        val lines = if (web && !behind) tall else low
        (if (lines === low) tall else low).hide()
        if (traffic != null) lines.show(kit.text(R.string.radio_traffic), origin(traffic, station), alone = true)
        else lines.show(station.name, words(state), alone = false)

        showKeys(state, behind)
        showCorner(state)
        picture.show(state.slide, traffic ?: station, onlyLogo = traffic != null)
        showReception(state)
        presets?.show(state)
    }

    /** Whoever is behind live also hears the news of the station itself. */
    private fun origin(traffic: Station, station: Station) =
        if (traffic.id == station.id) kit.text(R.string.radio_traffic_own, station.name)
        else kit.text(R.string.radio_traffic_from, traffic.name, station.name)

    /** What stands with the name: how it goes with the station, or what it says about itself. */
    private fun words(state: RadioState): String = when (state.status) {
        Status.NONE -> state.text?.text.orEmpty()
        Status.MUTED -> kit.text(R.string.radio_muted)
        Status.TUNING -> kit.text(R.string.radio_tuning)
        Status.NO_SIGNAL -> kit.text(R.string.radio_no_signal)
        Status.NO_SIGNAL_NO_DATA -> kit.text(R.string.radio_no_signal_no_data)
        Status.GOING_ONLINE -> kit.text(R.string.radio_going_online)
        Status.CONNECTING -> kit.text(R.string.radio_connecting)
        Status.BUFFERING -> kit.text(R.string.radio_buffering, state.percent)
        Status.RECONNECTING -> kit.text(R.string.radio_reconnecting)
        Status.NO_ANSWER -> kit.text(R.string.radio_no_answer)
        Status.UNPLAYABLE -> kit.text(R.string.radio_unplayable)
        Status.DATA_USED_UP -> kit.text(R.string.radio_data_used)
        Status.PAUSED -> kit.text(if (state.kept > 0) R.string.radio_paused else R.string.radio_stopped)
    }

    private fun mainKey(): Key = board.add(Key(kit)).apply {
        plate(palette.main, 0, layout.keys.radius)
        ink = palette.ink
        iconSize = layout.keys.playIcon
        textSize = layout.keys.playText
        gap = layout.keys.playGap
    }

    private fun playKey(glyph: Glyph?, size: Float, action: () -> Unit): Key = board.add(kit.key(palette, layout.keys.radius, action)).apply {
        icon = glyph
        iconSize = size
        stroke = 1.8f
    }

    private fun showKeys(state: RadioState, behind: Boolean) {
        val traffic = state.traffic != null
        val byPreset = !prefs.stepAll && library.presets.count { it != null } > 1
        previous.contentDescription = kit.text(if (byPreset) R.string.radio_previous_preset else R.string.radio_previous_station)
        next.contentDescription = kit.text(if (byPreset) R.string.radio_next_preset else R.string.radio_next_station)
        main.icon = if (state.on) Glyph.PAUSE else Glyph.PLAY
        val word = kit.text(if (state.on) R.string.radio_pause else R.string.radio_play)
        main.text = if (layout.keys.roomy || !behind) word else ""
        main.contentDescription = word

        val (area, gap, side) = layout.keys.run { Triple(area, gap, side) }
        val left = if (traffic) listOf() else if (ruler == null) listOf(previous) else listOf(previous, back)
        val right = if (traffic) listOf() else if (behind) listOf(live, next) else listOf(next)
        val middle = if (traffic) skip else main
        for (key in listOf(previous, back, live, next, main, skip)) key.visibility = if (key in left || key in right || key === middle) View.VISIBLE else View.GONE
        board.run {
            left.forEachIndexed { i, key -> key.at(area.x + i * (side + gap), area.y, side, area.h) }
            right.forEachIndexed { i, key -> key.at(area.right - (right.size - i) * (side + gap) + gap, area.y, side, area.h) }
            middle.at(area.x + left.size * (side + gap), area.y, area.w - (left.size + right.size) * (side + gap), area.h)
        }
    }

    private fun showCorner(state: RadioState) {
        val traffic = state.traffic != null
        val slot = library.slotOf(state.station?.id)
        val song = state.song(app.now())
        val kept = library.isKept(song)
        val words = layout.corner.text > 0
        val starName = if (slot < 0) kit.text(R.string.radio_save) else kit.text(R.string.radio_preset, slot + 1)
        star.solid = slot >= 0
        star.contentDescription = starName
        if (words) star.text = starName
        val keepName = kit.text(if (kept) R.string.radio_kept else R.string.radio_keep)
        keep.icon = if (kept) Glyph.CHECK else Glyph.KEEP_SONG
        keep.contentDescription = keepName
        if (words) keep.text = keepName
        star.visibility = if (traffic) View.GONE else View.VISIBLE
        keep.visibility = if (traffic || song == null) View.GONE else View.VISIBLE
        val corner = layout.corner.area
        val wide = layout.cornerKey
        board.run {
            star.at(corner.right - wide, corner.y, wide, corner.h)
            keep.at(corner.right - 2 * wide - layout.corner.gap, corner.y, wide, corner.h)
        }
    }

    private fun keepSong() {
        val song = radio.state.song(app.now()) ?: return
        val kept = library.songs.find { it.title == song.title && it.artist == song.artist }
        if (kept != null) library.forget(kept) else library.keep(song)
    }

    /** The star when the screen has no presets: the station still gets the first free place. */
    private fun saveOrOpen() {
        val station = radio.state.station ?: return
        val free = library.freeSlot(prefs.slots)
        if (library.slotOf(station.id) < 0 && free >= 0) library.setPreset(free, station.id)
        else host.go(Place.Stations(me.ri3d.welle.ui.Group.Presets))
    }

    private fun showReception(state: RadioState) {
        val station = state.station ?: return
        val web = station.isWeb
        val spot = state.spot ?: station.spots.firstOrNull()
        val level = if (web || state.online) null else state.signal
        val channel = spot?.let { Band.channel(it.khz) + " · " + Band.mhz(it.khz) + " MHz" }.orEmpty()
        if (layout.fullHeader) {
            val details = if (web || state.online) state.stream else listOf(spot?.ensemble.orEmpty(), channel).filter { it.isNotEmpty() }.joinToString(" · ")
            header.show(level, if (web) kit.text(R.string.radio_web) else if (state.online) kit.text(R.string.radio_online) else "", if (prefs.details) details else "")
        }
        val card = reception ?: return
        val technical = prefs.details && !state.online
        when {
            state.online -> card.show(null, kit.text(R.string.radio_online), kit.text(R.string.radio_no_dab))
            web -> card.show(null, kit.text(R.string.radio_web), if (technical && state.stream.isNotEmpty()) state.stream else kit.text(R.string.radio_online))
            technical -> card.show(level, spot?.ensemble.orEmpty(), channel)
            else -> card.show(level, kit.texts(R.array.radio_signal)[state.signal], if (station.plus) "DAB+" else "DAB")
        }
    }

    /** The reception in words, for layouts whose header has no room for it. */
    private inner class Reception(kit: Kit, private val card: ReceptionCard) : Board(kit) {
        private val title = add(Label(kit, card.title, Weight.SEMIBOLD, card.titleLine, palette.fg, least = card.title * .7f))
        private val text = add(Label(kit, card.text, Weight.MEDIUM, card.textLine, palette.muted, least = card.text * .8f))
        private val bars = add(SignalBars(kit, palette, card.bars))

        init {
            fill = palette.well
            border = palette.edge
            radius = card.radius
        }

        fun show(level: Int?, title: String, text: String) {
            this.title.text = title
            this.text.text = text
            if (level != null) bars.level = level
            bars.visibility = if (level != null) View.VISIBLE else View.GONE
        }

        override fun arrange(w: Float, h: Float) {
            val inner = w - 2 * card.pad - card.bars - 14
            val top = (h - card.titleLine - card.textLine) / 2
            title.at(card.pad + 2, top, inner - 4, card.titleLine)
            text.at(card.pad + 2, top + card.titleLine, inner - 4, card.textLine)
            bars.at(w - card.pad - 2 - card.bars, (h - card.bars) / 2, card.bars, card.bars)
        }
    }

    private companion object {
        /** Nothing is heard from the antenna, so the needle on the dial loses its colour. */
        val SILENT = setOf(Status.NO_SIGNAL, Status.NO_SIGNAL_NO_DATA, Status.GOING_ONLINE, Status.UNPLAYABLE)
    }
}
