package me.ri3d.welle.system

import me.ri3d.welle.Welle
import me.ri3d.welle.data.Loop

/** Where the application and the activity connect Welle with the rest of Android. For the main thread. */
object ServiceLink {
    internal lateinit var presence: Presence
        private set

    /** For the application to call once, as soon as everything is there. From then on the service, the controls and the launcher follow the radio. */
    fun follow(welle: Welle, wheel: KeyWheel, loop: Loop) {
        presence = Presence(welle, wheel, loop)
        Dashboard(welle, loop).start()
    }

    /** Whether Welle is on the screen. The activity sets it in onStart and takes it back in onStop. */
    var appVisible: Boolean
        get() = presence.visible
        set(value) {
            presence.visible = value
        }
}
