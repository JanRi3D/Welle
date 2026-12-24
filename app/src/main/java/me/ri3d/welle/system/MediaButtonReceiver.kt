package me.ri3d.welle.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.KeyEvent
import me.ri3d.welle.data.parcel

/** Gets the media buttons for which the system has chosen Welle: before Android 5 all of them, later on those that are pressed while the radio is closed. */
class MediaButtonReceiver : ButtonReceiver(Way.MEDIA_BUTTON)

/** Gets the media buttons that an app sends to Welle alone, to everyone at once, or to everyone in turn, as far as nobody before Welle has kept them. */
class LooseButtonReceiver : ButtonReceiver(Way.BUTTON_FOR_ALL)

/** Gets those that go to everyone in turn while the radio is in use. Then Welle is asked before all others. */
internal class FirstButtonReceiver : ButtonReceiver(Way.BUTTON_FOR_ALL) {
    override fun onReceive(context: Context, intent: Intent) {
        // Those for everyone at once also reach the other one, and would count twice. From Android 8 on only if they name Welle.
        if (isOrderedBroadcast || Build.VERSION.SDK_INT >= 26 && intent.`package` == null) super.onReceive(context, intent)
    }
}

abstract class ButtonReceiver internal constructor(private val way: Way) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MEDIA_BUTTON) return
        val event = intent.parcel<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (ServiceLink.presence.mediaButton(event, way) && isOrderedBroadcast) abortBroadcast()
    }
}
