package me.ri3d.welle

import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Place

/** A made-up state of the app to look at, without an adapter or a network. Only debug builds have scenes. */
interface Scene {
    val welle: Welle
    val places: List<Place>

    /** The screen was built. */
    fun ready(host: Host)
}
