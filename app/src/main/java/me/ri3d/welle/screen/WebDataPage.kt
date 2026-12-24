package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.Usage
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Segments
import me.ri3d.welle.ui.WebTab
import me.ri3d.welle.ui.Weight

/** How much mobile data the radio may use, and how much it has used. */
class WebDataPage(host: Host, place: Place.Web = Place.Web(WebTab.DATA)) : WebPage(host, place) {
    private val prefs = app.prefs
    private val meter = app.meter

    private val web = amount()
    private val dab = amount()
    private val before = amount()
    private val total = Label(kit, 92f, Weight.SEMIBOLD, 99f, P.fg, least = 60f, spacing = -.01f, tabular = true)
    private lateinit var month: Label
    private lateinit var monthBefore: Row

    private val onUsage: (Usage) -> Unit = { show() }

    init {
        columns(
            Column(kit).apply {
                heading(text(R.string.web_sound))
                options(
                    prefs::quality,
                    listOf(
                        Triple(text(R.string.web_low), text(R.string.web_low_note), Quality.LOW),
                        Triple(text(R.string.web_medium), text(R.string.web_medium_note), Quality.MEDIUM),
                        Triple(text(R.string.web_best), text(R.string.web_best_note), Quality.BEST),
                    ),
                )
                prose(text(R.string.web_sound_note), size = 20f, line = 27f)
            },
            Column(kit).apply {
                month = heading("")
                part(total) { 113f }
                row(Row(kit, text(R.string.web_used_web), "", web, AMOUNT, 32f), most = 84f)
                row(Row(kit, text(R.string.web_used_dab), text(R.string.web_used_dab_note), dab, AMOUNT, 32f), most = 100f)
                monthBefore = row(Row(kit, "", "", before, AMOUNT, 32f), most = 84f)
            },
            Column(kit).apply {
                heading(text(R.string.web_limit))
                val limits = listOf(0, 500, 1000, 2000)
                val limit = Segments(kit, limits.map(::name), limits.indexOf(prefs.dataLimit), pad = 8f, least = 54f) { prefs.dataLimit = limits[it] }
                row(Row(kit, text(R.string.web_tell_me), "", limit, limit.wide, limit.tall))
                choice(
                    text(R.string.web_and_then), "", prefs::atLimit,
                    listOf(text(R.string.web_go_on) to AtLimit.GO_ON, text(R.string.web_low) to AtLimit.LOW, text(R.string.web_stop) to AtLimit.STOP),
                )
                stepper(
                    text(R.string.web_from_day), text(R.string.web_from_day_note), prefs::dataFromDay,
                    text(R.string.web_earlier), text(R.string.web_later), Int::toString,
                ) { day, by -> (day + by).coerceIn(1, 28) }
            },
        )
    }

    private fun name(limit: Int) = when {
        limit == 0 -> text(R.string.web_off)
        limit < 1000 -> "$limit MB"
        else -> "${limit / 1000} GB"
    }

    private fun amount() = Label(kit, 27f, Weight.SEMIBOLD, 32f, P.fg, Align.END, tabular = true)

    private fun show() {
        val used = meter.month
        total.text = WebAmount.of(used.total, kit.locale)
        web.text = WebAmount.of(used.web, kit.locale)
        dab.text = WebAmount.of(used.dab, kit.locale)
        before.text = WebAmount.of(meter.lastMonth.total, kit.locale)
        val now = WebMonth.of(meter.since, kit.locale)
        month.text = if (now.day == 1) text(R.string.web_used_in, now.name) else text(R.string.web_used_since, now.day, now.name)
        val last = now.before()
        monthBefore.title = if (now.day == 1) last.name else text(R.string.web_from, last.day, last.name)
    }

    override fun shown() {
        meter.changes += onUsage
        show()
    }

    override fun hidden() {
        super.hidden()
        meter.changes -= onUsage
    }

    private companion object {
        /** The width for the largest amounts. */
        const val AMOUNT = 130f
    }
}
