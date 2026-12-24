package me.ri3d.welle.screen

import android.content.pm.PackageManager
import me.ri3d.welle.R
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.radio.Notice
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanState
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight

/** Looks for stations: how far the tuner is, what it has found, and what becomes of the list. */
class ScanScreen(host: Host) : ScanFrame(host) {
    private val radio = app.radio

    private val words = BigWords(board, layout.words, palette)
    private val dial = put(ScanDial(kit, palette, layout.dialScale), layout.dial)
    private val modes: List<ChoiceCard>
    private val counted: Label
    private val number: Label
    private val nothing: Label
    private val found = ScanFound(kit, palette, layout.found)

    private var scan: ScanState? = null
    private var notice: Notice? = null

    private val onRadio: (RadioState) -> Unit = ::show

    init {
        addHead()
        heading(layout.heading, text(R.string.scan_list))
        val notes = kit.texts(R.array.scan_mode_notes)
        modes = kit.texts(R.array.scan_modes).mapIndexed { i, title ->
            put(ChoiceCard(kit, palette, layout.mode, title, notes[i]), layout.modes[i]).apply { onTap { radio.setScanMode(ScanMode.entries[i]) } }
        }
        counted = heading(layout.count, "")
        number = put(Label(kit, layout.headingText, Weight.SEMIBOLD, layout.count.h, palette.fg, Align.END, tabular = true), layout.count)
        nothing = put(Label(kit, layout.hintText, Weight.MEDIUM, layout.hintLine, palette.fg, maxLines = 2), layout.list)
        put(found.view, layout.list)
    }

    private fun addHead() {
        val back = Key(kit).apply {
            icon = Glyph.ARROW_BACK
            iconSize = layout.headText
            stroke = 1.8f
            text = text(R.string.scan_title)
            textSize = layout.headText
            gap = layout.headText * .44f
            start = SIDE
            ink = palette.fg
            radius = 18f
            onTap(host::back)
        }
        // As wide as its content and a little more, or rounding to whole pixels could cut the title.
        layout.head.let { board.add(back, it.x - SIDE, it.y, minOf(it.w, back.wide() + 2) + 2 * SIDE, it.h) }
        put(Key(kit), layout.home).apply {
            val style = layout.radio.nav
            plate(palette.well, palette.edge, style.radius)
            ink = palette.fg
            icon = Glyph.HOME
            iconSize = style.icon
            stacked = true
            contentDescription = text(R.string.radio_home)
            if (style.text > 0) {
                text = text(R.string.radio_home)
                textSize = style.text
            }
            onTap(host::home)
        }
    }

    override fun shown() {
        radio.changes += onRadio
        show(radio.state)
    }

    override fun hidden() {
        radio.changes -= onRadio
    }

    override fun back(): Boolean {
        radio.leaveScan()
        return false
    }

    /** The button of the steering wheel that opens the radio leaves this screen as well. */
    override fun job(job: Job): Boolean {
        if (job == Job.OPEN) radio.leaveScan()
        return false
    }

    private fun show(state: RadioState) {
        val scan = state.scan
        val step = ScanStep.of(scan)
        // What was found is good to know without the adapter, too.
        val notice = if (step == ScanStep.FOUND) null else state.adapterNotice()
        if (scan == this.scan && notice == this.notice) return
        this.scan = scan
        this.notice = notice

        if (notice == null) showStep(step, scan) else showNotice(notice)
        when (step) {
            ScanStep.PAUSED -> offerBeside(text(R.string.scan_discard), radio::discardScan)
            ScanStep.FOUND -> offerBeside(text(R.string.scan_again), ::scanAgain)
            else -> offerNothingBeside()
        }
        dial.done = scan.placesDone
        dial.marks = scan.places
        modes.forEachIndexed { i, card -> card.on = i == scan.mode.ordinal }
        counted.text = text(if (step == ScanStep.FOUND) R.string.scan_all_found else R.string.scan_so_far)
        number.text = scan.found.size.toString()
        nothing.text = if (scan.found.isNotEmpty()) "" else text(if (step == ScanStep.NOTHING) R.string.scan_nothing_found else R.string.scan_nothing_yet)
        found.show(scan.found, growing = step == ScanStep.RUNNING)
    }

    private fun showStep(step: ScanStep, scan: ScanState) = when (step) {
        ScanStep.READY -> {
            words.show(text(R.string.scan_ready), text(R.string.scan_ready_text))
            offer(text(R.string.scan_start), action = radio::startScan)
        }
        ScanStep.RUNNING -> {
            words.show(text(R.string.scan_percent, scan.percent), text(R.string.scan_running_text), layout.counter)
            offer(text(R.string.scan_stop), action = radio::pauseScan)
        }
        ScanStep.PAUSED -> {
            words.show(text(R.string.scan_paused, scan.percent), text(R.string.scan_paused_text))
            offer(text(R.string.scan_continue), action = radio::continueScan)
        }
        ScanStep.FOUND -> {
            val count = scan.found.size
            words.show(if (count == 1) text(R.string.scan_found_one) else text(R.string.scan_found, count), result(scan))
            offer(text(R.string.scan_listen), Glyph.PLAY, ::listen)
        }
        ScanStep.NOTHING -> {
            words.show(text(R.string.scan_nothing), text(R.string.scan_nothing_text))
            offer(text(R.string.scan_again), action = radio::startScan)
        }
    }

    /** What the scan did to the list of stations. */
    private fun result(scan: ScanState): String = when (scan.mode) {
        ScanMode.ADD -> when (val fresh = scan.fresh) {
            0 -> text(R.string.scan_added_none)
            1 -> text(R.string.scan_added_one)
            else -> text(R.string.scan_added, kit.texts(R.array.scan_numbers).getOrNull(fresh - 2) ?: fresh.toString())
        }
        ScanMode.RENEW -> text(R.string.scan_renewed)
        ScanMode.START_OVER -> text(R.string.scan_started_over)
    }

    /** Without the adapter this screen says the same as the radio, and looks for the adapter instead of stations. */
    private fun showNotice(notice: Notice) {
        val (title, words) = when (notice) {
            Notice.NO_ADAPTER -> R.string.notice_no_adapter to R.string.notice_no_adapter_text
            Notice.SEARCH_OFF -> R.string.notice_search_off to R.string.notice_search_off_text
            Notice.ALLOW_USB -> R.string.notice_allow to R.string.notice_allow_text
            Notice.USB_DENIED -> R.string.notice_denied to R.string.notice_denied_text
            Notice.UNSUPPORTED -> R.string.notice_unsupported to R.string.notice_unsupported_text
            Notice.STARTING -> R.string.notice_starting to R.string.notice_starting_text
            Notice.UNPLUGGED -> R.string.notice_unplugged to R.string.notice_unplugged_text
            // Not about the adapter, see [adapterNotice].
            Notice.NO_STATIONS, Notice.NO_WEB -> return
        }
        this.words.show(text(title), text(words))
        when (notice) {
            Notice.STARTING -> offer(text(R.string.notice_moment), action = null)
            Notice.SEARCH_OFF -> offer(text(R.string.notice_search_off_key), Glyph.AGAIN, radio::search)
            else -> offer(text(R.string.notice_search_again), Glyph.AGAIN, radio::search)
        }
    }

    /** Without the adapter this leads back to the start, where the screen says what is wrong with it. */
    private fun scanAgain() = if (radio.state.tuner == TunerState.READY) radio.startScan() else radio.discardScan()

    /** After the first scan two questions come before the radio, if Android can start Welle with the adapter at all. */
    private fun listen() {
        radio.discardScan()
        radio.play()
        val canStart = host.activity.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        if (!app.prefs.welcomed && canStart) host.swap(Place.StartCar()) else host.radio()
    }

    private companion object {
        /** The room left and right of the arrow and the title while they are pressed. */
        const val SIDE = 16f
    }
}
