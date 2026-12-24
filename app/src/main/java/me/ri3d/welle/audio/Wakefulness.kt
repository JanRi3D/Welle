package me.ri3d.welle.audio

import android.content.Context
import android.os.PowerManager
import android.util.Log

/** Keeps the processor running while the screen is off. Needs the permission WAKE_LOCK, and does nothing without it. */
internal class Wakefulness(context: Context) {
    private val lock = (context.getSystemService(Context.POWER_SERVICE) as PowerManager?)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "welle:player")
        ?.apply { setReferenceCounted(false) }

    private var isOn = false

    fun set(on: Boolean) {
        if (on == isOn) return
        isOn = on
        try {
            @Suppress("WakelockTimeout") // The radio may play for days.
            if (on) lock?.acquire() else lock?.release()
        } catch (e: RuntimeException) {
            Log.w("Welle", "Cannot keep the device awake: $e")
        }
    }
}
