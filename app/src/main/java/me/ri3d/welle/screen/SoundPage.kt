package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page

/** How loud Welle is, how it makes room for other apps, the traffic news, and how far one can go back. */
class SoundPage(host: Host) : SettingsScreen(host, Page.SOUND, host.kit.text(R.string.sound_title)) {
    private val prefs = app.prefs
    private lateinit var volumeThen: Row
    private lateinit var whilePaused: Row
    private val follow: (String) -> Unit = { name -> if (name == Prefs::muteForOthers.name || name == Prefs::traffic.name) showUsable() }

    init {
        columns(
            Column(kit).apply {
                heading(text(R.string.sound_welle))
                stepper(text(R.string.sound_volume), "", prefs::volume, text(R.string.sound_lower), text(R.string.sound_raise), ::percent) { volume, by ->
                    (volume + 10 * by).coerceIn(50, 100)
                }
                switch(text(R.string.sound_even), text(R.string.sound_even_note), prefs::evenVolume)
                switch(text(R.string.sound_noise), text(R.string.sound_noise_note), prefs::lessNoise)
            },
            Column(kit).apply {
                heading(text(R.string.sound_others))
                switch(text(R.string.sound_mute), text(R.string.sound_mute_note), prefs::muteForOthers)
                volumeThen = choice(text(R.string.sound_then), text(R.string.sound_then_note), prefs::volumeForOthers, listOf(25, 50, 75).map { percent(it) to it }, pad = 9f)
            },
            Column(kit).apply {
                heading(text(R.string.sound_traffic_and_back))
                switch(text(R.string.sound_traffic), text(R.string.sound_traffic_note), prefs::traffic)
                whilePaused = switch(text(R.string.sound_paused), text(R.string.sound_paused_note), prefs::trafficWhilePaused)
                choice(text(R.string.sound_back), text(R.string.sound_back_note), prefs::goBack, listOf(0, 5, 10).map { minutes(it) to it }, pad = 9f)
            },
        )
    }

    private fun percent(part: Int) = text(R.string.sound_percent, part)

    private fun minutes(n: Int) = if (n == 0) text(R.string.sound_off) else text(R.string.sound_minutes, n)

    private fun showUsable() {
        volumeThen.usable(!prefs.muteForOthers)
        whilePaused.usable(prefs.traffic)
    }

    override fun shown() {
        prefs.changes += follow
        showUsable()
    }

    override fun hidden() {
        prefs.changes -= follow
    }
}
