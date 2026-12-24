package me.ri3d.welle.demo

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.Status
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Place
import android.util.Log
import android.view.View
import android.view.ViewGroup

/** The radio screen in all its states and shapes, and the messages in its place. */
val radioBoards: Boards = mapOf(
    "Main" to { shot() },
    "Day" to { looks.sky = "day"; shot(3) },
    "Web" to { looks.sky = "dusk"; shot(12) },
    "Logo" to { prefs.slideshow = false; shot(6) },
    "Bars" to { looks.sky = "dawn"; prefs.backdrop = Backdrop.BARS; shot(10) { copy(slide = null) } },
    "Paused" to { looks.sky = "dusk"; shot(1) { copy(on = false, status = Status.PAUSED, behind = 90, kept = 420) } },
    "RadioFlight" to { looks.sky = "Ion"; shot() },
    "RadioFlightDay" to { looks.sky = "Dawn"; shot(1) },
    "RadioClassic" to { looks.sky = "Walnut"; shot(9) },
    "Mine" to { shot { host -> press(host, "Preset 1") } },
    "Preset" to { shot { host -> press(host, "Fritz", hold = true) } },
    "Details" to { prefs.details = true; shot() },
    "Traffic" to { looks.sky = "day"; shot(0) { copy(traffic = list[3].station) } },
    "Behind" to {
        library.keep(radio.state.song(now)!!)
        shot(0) { copy(behind = 150, kept = 420) }
    },
    "Online" to { shot(0) { copy(online = true, signal = 0, stream = "AAC 96 kbps") } },
    "NoSignal" to { looks.sky = "day"; prefs.slideshow = false; shot(7) { copy(status = Status.NO_SIGNAL, signal = 0) } },
    "Eight" to { prefs.presetLayout = PresetLayout.EIGHT; shot() },
    "Side" to { prefs.presetLayout = PresetLayout.SIDE; prefs.pages = 2; shot() },
    "Bare" to { prefs.presetLayout = PresetLayout.NONE; shot() },
    "Square" to { prefs.presetLayout = PresetLayout.FOUR; prefs.pages = 5; shot(size = "1280x720") },
    "Compact" to { prefs.presetLayout = PresetLayout.FOUR; prefs.pages = 5; shot(size = "800x480") },
    "Notice" to { empty(); shot(null) },
    "NoAdapter" to { notice("night", TunerState.NONE) },
    "AllowUsb" to { notice("day", TunerState.ASKING) },
    "Denied" to { notice("night", TunerState.DENIED) },
    "Unsupported" to { notice("night", TunerState.UNSUPPORTED) },
    "Starting" to { notice("dusk", TunerState.STARTING) },
    "Unplugged" to { notice("day", TunerState.LOST) },
    "SearchOff" to { prefs.searchAtStart = false; notice("night", TunerState.NONE, searched = false) },
    "NoWeb" to {
        empty()
        radio.set(RadioState(tuner = TunerState.NONE, searched = true))
        Shot(Place.Radio(web = true))
    },
)

private fun World.shot(station: Int? = 0, size: String = "", then: (Host) -> Unit = {}, change: RadioState.() -> RadioState = { this }): Shot {
    if (station != null) radio.set(playing(list[station].station).change())
    return Shot(Place.Radio(), size = size, then = then)
}

private fun World.shot(then: (Host) -> Unit) = shot(0, "", then)

private fun World.notice(sky: String, tuner: TunerState, searched: Boolean = true): Shot {
    looks.sky = sky
    radio.set(RadioState(station = list[0].station, tuner = tuner, searched = searched))
    return Shot(Place.Radio(page = 0))
}

/** Presses what has this name on the screen. */
fun press(host: Host, name: String, hold: Boolean = false) {
    fun find(view: View): View? = when {
        view.isClickable && view.contentDescription == name -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }
    val view = find(host.activity.window.decorView) ?: return Log.w("Demo", "Nothing here is called $name").let {}
    if (hold) view.performLongClick() else view.performClick()
}
