package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Language
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page

/** How Welle starts, what happens when one leaves it, and how it copes with bad reception. */
class GeneralPage(host: Host) : SettingsScreen(host, Page.GENERAL, host.kit.text(R.string.general_title)) {
    private val prefs = app.prefs
    private lateinit var allow: Row
    private val follow: (String) -> Unit = { name -> if (name == Prefs::startWithCar.name || name == Prefs::showAtStart.name) checkAllowed() }

    init {
        columns(
            Column(kit).apply {
                heading(text(R.string.general_start))
                // Each language is named in itself, so that everybody finds the way back.
                choice(text(R.string.general_language), "", prefs::language, listOf(text(R.string.general_language_auto) to Language.AUTO, "English" to Language.ENGLISH, "Deutsch" to Language.GERMAN))
                switch(text(R.string.general_with_car), text(R.string.general_with_car_note), prefs::startWithCar)
                choice(text(R.string.general_at_start), "", prefs::showAtStart, listOf(text(R.string.general_show) to true, text(R.string.general_only_play) to false), pad = 10f)
                allow = link(text(R.string.general_allow), text(R.string.general_allow_note)) {
                    if (!host.askToCover()) host.say(text(R.string.general_cannot_allow))
                }
            },
            Column(kit).apply {
                heading(text(R.string.general_leave))
                choice(text(R.string.general_home), text(R.string.general_home_note), prefs::homeKeepsPlaying, listOf(text(R.string.general_plays_on) to true, text(R.string.general_stops) to false), pad = 10f)
                switch(text(R.string.general_back), text(R.string.general_back_note), prefs::backCloses)
                switch(text(R.string.general_others), text(R.string.general_others_note), prefs::closeForOthers)
            },
            Column(kit).apply {
                heading(text(R.string.general_reception))
                switch(text(R.string.general_follow), text(R.string.general_follow_note), prefs::follow)
                switch(text(R.string.general_online), text(R.string.general_online_note), prefs::online)
                switch(text(R.string.general_steady), text(R.string.general_steady_note), prefs::steady)
                switch(text(R.string.general_adapter), text(R.string.general_adapter_note), prefs::searchAtStart)
            },
        )
    }

    /** Newer versions of Android do not let Welle come to the front by itself, unless the listener has allowed it. */
    private fun checkAllowed() {
        allow.visibility = if (prefs.startWithCar && prefs.showAtStart && !host.mayComeUp()) View.VISIBLE else View.GONE
        allow.refit()
    }

    override fun shown() {
        prefs.changes += follow
        checkAllowed()
    }

    override fun hidden() {
        prefs.changes -= follow
    }
}
