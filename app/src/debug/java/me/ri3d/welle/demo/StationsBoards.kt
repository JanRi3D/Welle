package me.ri3d.welle.demo

import android.view.View
import android.view.ViewGroup
import android.widget.GridView
import me.ri3d.welle.R
import me.ri3d.welle.data.Song
import me.ri3d.welle.ui.Group
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Place
import java.util.Calendar

/** The station list, the presets, also while they are put in order, and the songs. */
val stationBoards: Boards = mapOf(
    "Stations" to { stations() },
    "StationsDay" to { looks.sky = "day"; stations(Group.Presets) },
    "Reorder" to { stations(Group.Presets, edit = true) { host -> press(host, host.kit.text(R.string.radio_preset_taken, 8, "Dlf Nova")) } },
    "Songs" to { stations(Group.Songs) },
    "Search" to { stations(words = "dlf") },
    "SaveAs" to { stations { host -> scrollTo(host, 13) { press(host, "Schwarzwaldradio", hold = true) } } },
)

private fun World.stations(group: Group = Group.All, edit: Boolean = false, words: String = "", then: (Host) -> Unit = {}): Shot {
    keepSongs()
    return Shot(Place.Radio(), Place.Stations(group, edit, words), then = then)
}

private fun World.keepSongs() {
    fun at(day: Int, hour: Int, minute: Int) = Calendar.getInstance().run {
        clear()
        set(2026, Calendar.DECEMBER, day, hour, minute)
        timeInMillis
    }
    library.keep(Song("Three Romances", "Clara Schumann", "Klassik Radio", at(18, 20, 15)))
    library.keep(Song("Blue Hour", "Harbour Lights", "Radio Paradise", at(20, 9, 40)))
    library.keep(Song("Window Seat", "Late Train", "Dlf Nova", at(23, 17, 30)))
    library.keep(Song("Low Tide", "Slow River", "Groove Salad", at(23, 19, 47)))
    library.keep(Song("Saturday", "Paper Planes", "Fritz", at(24, 8, 21)))
    library.keep(Song("Long Way Home", "Night Drive", "radioeins", at(24, 14, 5)))
}

/** Scrolls the list so far that an entry can be seen, also on small screens. */
private fun scrollTo(host: Host, position: Int, then: () -> Unit) {
    fun find(view: View): GridView? = view as? GridView ?: (view as? ViewGroup)?.run { (0 until childCount).firstNotNullOfOrNull { find(getChildAt(it)) } }
    val grid = find(host.activity.window.decorView)!!
    grid.post {
        if (position > grid.lastVisiblePosition) grid.setSelection(position)
        grid.post(then)
    }
}
