package me.ri3d.welle.system

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.KeyEvent

/**
 * Broadcasts with which some head units and launchers tell a music app what to do. [heard] gets the media key that
 * means the same. Real media buttons that are sent to everyone in turn come to Welle first while it is [listening].
 */
internal class CarCommands(private val context: Context, private val heard: (key: Int, way: Way) -> Unit) : BroadcastReceiver() {
    private val buttons = FirstButtonReceiver()

    var listening = false
        set(value) {
            if (field == value) return
            field = value
            if (value) register() else for (receiver in listOf(this, buttons)) context.unregisterReceiver(receiver)
        }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun register() {
        val filter = IntentFilter(COMMAND)
        for (command in KEYS.keys) filter.addAction("$COMMAND.$command")
        // Otherwise the music app of the head unit would be asked first, and would keep every button for itself.
        val first = IntentFilter(Intent.ACTION_MEDIA_BUTTON).apply { priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1 }
        for ((receiver, wanted) in listOf(this to filter, buttons to first)) {
            if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, wanted, Context.RECEIVER_EXPORTED)
            else context.registerReceiver(receiver, wanted)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != COMMAND) return tell(action.substringAfterLast('.'), Way.COMMAND_ACTION)
        val command = try {
            intent.getStringExtra("command")
        } catch (e: RuntimeException) {
            // Something else in the extras is of a class that only the sender knows.
            null
        }
        tell(command, Way.COMMAND)
    }

    private fun tell(command: String?, way: Way) {
        heard(KEYS[command] ?: return, way)
    }

    private companion object {
        const val COMMAND = "com.android.music.musicservicecommand"
        val KEYS = mapOf(
            "next" to KeyEvent.KEYCODE_MEDIA_NEXT,
            "previous" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            "togglepause" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            "play" to KeyEvent.KEYCODE_MEDIA_PLAY,
            "pause" to KeyEvent.KEYCODE_MEDIA_PAUSE,
            "stop" to KeyEvent.KEYCODE_MEDIA_STOP,
        )
    }
}
