package me.ri3d.welle

import android.content.Context
import me.ri3d.welle.data.Backups
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Logos
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Storage
import me.ri3d.welle.look.Looks
import me.ri3d.welle.net.DataMeter
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.radio.Radio
import me.ri3d.welle.system.Wheel
import java.io.File

/** The parts of the app that live as long as its process. */
class Welle(
    val context: Context,
    val prefs: Prefs,
    val library: Library,
    val logos: Logos,
    val looks: Looks,
    val radio: Radio,
    val search: WebSearch,
    val meter: DataMeter,
    val wheel: Wheel,
    val backups: Backups,
    val storage: Storage,
    /** The listener's own picture for behind the slideshow, if there is one. */
    val ownPicture: File,
    /** Milliseconds since 1970. Demos stop the time. */
    val now: () -> Long = System::currentTimeMillis,
)
