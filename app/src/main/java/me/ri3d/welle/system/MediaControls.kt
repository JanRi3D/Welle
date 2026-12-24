package me.ri3d.welle.system

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.KeyEvent
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Loop

/** Shows the radio on the lock screen and in Bluetooth displays, and gets the media buttons. */
internal interface MediaControls {
    interface Listener {
        /** A button on one of these displays. [key] is the key that means the same. */
        fun pressed(job: Job, key: Int)

        /** A media button, on the steering wheel for example. True if it is one of ours. */
        fun mediaButton(event: KeyEvent): Boolean
    }

    /** The radio is in use from now on, so the media buttons are for Welle. */
    fun begin()
    fun show(onAir: OnAir, picture: Bitmap?)

    /** The radio is closed. A media button can start it again. */
    fun end()

    /**
     * Whose words launchers show, if they have been told: true for those of Welle, false for those of another player. The
     * buttons beside them, which go to every app, are for this one.
     */
    val isShown: Boolean? get() = null

    /** Makes the notification one of a media player, where Android knows such. */
    fun dress(card: Notification.Builder, onAir: OnAir)

    companion object {
        fun of(context: Context, loop: Loop, listener: Listener): MediaControls =
            if (Build.VERSION.SDK_INT >= 21) SessionControls(context, listener) else RemoteControls(context, loop)
    }
}
