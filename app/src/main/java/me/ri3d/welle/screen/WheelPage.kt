package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Job
import me.ri3d.welle.look.Palette
import me.ri3d.welle.system.KeyWheel
import me.ri3d.welle.system.Wheel
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** Which button on the steering wheel does what. */
class WheelPage(host: Host) : SettingsScreen(host, Page.WHEEL, host.kit.text(R.string.wheel_title)) {
    private val wheel = app.wheel
    private val onWheel: (Wheel) -> Unit = { show() }
    private val cards = Job.entries.map { job -> WheelCard(kit, ICONS[job.ordinal], name(job)).apply { onTap { ask(job, null) } } }

    /** The question is open and waits for a button. */
    private var asking = false

    /** The button that was pressed last while it was open. */
    private var heard: Int? = null

    init {
        val swap = plainKey(text(R.string.wheel_swap), Glyph.SWAP, wheel::swap).apply {
            iconSize = 32f
            textSize = 25f
            gap = 16f
        }
        val swapWide = swap.wide() + 2 * 36
        val where = Label(kit, 22f, Weight.REGULAR, 30f, P.muted, maxLines = 5, middle = true)
        where.text = text(R.string.wheel_where)
        val table = Board(kit).apply {
            cards.forEach(::add)
            arranged { w, _ ->
                val wide = (w - GAP) / 2
                cards.forEachIndexed { i, card -> card.at(i % 2 * (wide + GAP), i / 2 * (CARD + GAP), wide, CARD) }
            }
        }
        val below = Board(kit).apply {
            add(swap)
            add(where)
            arranged { w, h ->
                swap.at(0f, (h - SWAP) / 2, swapWide, SWAP)
                where.at(swapWide + 28, 0f, w - swapWide - 28, h)
            }
        }
        columns(Column(kit).apply {
            heading(text(R.string.wheel_how))
            part(table) { 3 * CARD + 2 * GAP }
            part(below, above = 22f) { maxOf(SWAP, where.tall(it - swapWide - 28)) }
        })
    }

    override fun shown() {
        wheel.changes += onWheel
        show()
    }

    override fun hidden() {
        wheel.changes -= onWheel
        // Away from here the buttons have to do their jobs again.
        if (asking) host.hideSheet()
    }

    private fun show() = cards.forEachIndexed { i, card ->
        card.show(wheel.keyFor(Job.entries[i])?.let { KeyWheel.name(it, kit) })
    }

    private fun name(job: Job) = when {
        app.prefs.stepAll && job == Job.NEXT -> text(R.string.radio_next_station)
        app.prefs.stepAll && job == Job.PREVIOUS -> text(R.string.radio_previous_station)
        else -> kit.texts(R.array.wheel_jobs)[job.ordinal]
    }

    /** Waits for the button for a job. [key] is the one that was pressed, if one was. */
    private fun ask(job: Job, key: Int?) {
        heard = key
        val cancel = Triple(text(R.string.app_cancel), Sheet.Style.PLAIN, host::hideSheet)
        val sheet = Sheet(kit).title(name(job))
        if (key == null) {
            sheet.prose(text(R.string.wheel_press)).prose(text(R.string.wheel_nothing))
            val remove = Triple(text(R.string.app_remove), Sheet.Style.DANGER) { give(job, null) }
            val buttons = if (wheel.keyFor(job) == null) arrayOf(cancel) else arrayOf(remove, cancel)
            sheet.buttons(*buttons, above = 26f)
        } else {
            val button = Label(kit, 46f, Weight.SEMIBOLD, 58f, P.fg, maxLines = 2, least = 32f)
            button.text = KeyWheel.name(key, kit)
            sheet.part(button, above = 14f) { button.tall(it) }
            val loser = Job.entries.find { it != job && wheel.keyFor(it) == key }
            if (loser != null) sheet.prose(text(R.string.wheel_taken, name(loser)), above = 4f)
            sheet.buttons(Triple(text(R.string.wheel_use), Sheet.Style.STRONG) { give(job, key) }, cancel, above = 26f)
        }
        // The system does nothing with the button either, such as opening the phone.
        sheet.keys = { event ->
            wheel.jobOf(event)
            event.keyCode == heard
        }
        sheet.closed = {
            asking = false
            wheel.learner = null
        }
        host.show(sheet)
        asking = true
        wheel.learner = { if (it != heard) ask(job, it) }
    }

    private fun give(job: Job, key: Int?) {
        host.hideSheet()
        wheel.assign(job, key)
        // Android would not let this button do anything while another app is on the screen.
        if (job == Job.OPEN && key != null && !host.mayComeUp()) host.askToCover()
    }

    private companion object {
        const val CARD = 124f
        const val GAP = 12f
        const val SWAP = 84f

        /** In the order of [Job]. */
        val ICONS = listOf(Glyph.NEXT, Glyph.PREVIOUS, Glyph.WHEEL_PAUSE, Glyph.BACK_30, Glyph.WHEEL_SONG, Glyph.WHEEL_RADIO)
    }
}

/** A job, and under it the button that does it. */
private class WheelCard(kit: Kit, glyph: Glyph, private val name: String) : Tap(kit) {
    private val icon = add(Outline(kit, glyph))
    private val title = add(Label(kit, 28f, Weight.SEMIBOLD, 35f, P.fg, least = 20f)).also { it.text = name }
    private val button = add(Label(kit, 22f, Weight.MEDIUM, 29f, least = 17f))
    private val arrow = add(Icon(kit, Glyph.CHEVRON, 30f, P.muted, 2.2f))

    init {
        fill = P.well
        radius = 22f
    }

    fun show(key: String?) {
        button.text = key ?: kit.text(R.string.wheel_no_button)
        button.color = if (key != null) P.fg else P.muted
        contentDescription = "$name. ${button.text}"
    }

    override fun arrange(w: Float, h: Float) {
        val wide = w - 2 * 28 - 40 - 24 - 24 - 30
        val top = (h - 35 - 29) / 2
        icon.at(28f, (h - 40) / 2, 40f, 40f)
        title.at(92f, top, wide, 35f)
        button.at(92f, top + 35, wide, 29f)
        arrow.at(w - 28 - 30, (h - 30) / 2, 30f, 30f)
    }

    private companion object {
        val P = Palette.SETTINGS
    }
}

/** An icon as thin lines, also if the radio screen has it as an area. */
private class Outline(kit: Kit, private val glyph: Glyph) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Palette.SETTINGS.fg
    }

    override fun onDraw(canvas: Canvas) {
        paint.strokeWidth = 1.8f * width / 24
        canvas.drawPath(glyph.path(width.toFloat()), paint)
    }
}
