package me.ri3d.welle.system

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log

/**
 * Keeps Welle alive and the car radio awake while the radio is in use, and takes orders from other apps. The activity being
 * removed from the list of recent apps does not end it.
 */
class RadioService : Service() {
    private val presence get() = ServiceLink.presence
    private val awake by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "welle:radio").apply { setReferenceCounted(false) }
    }
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        // Before anything else, even if there turns out to be nothing to do: Android insists on it.
        if (!toForeground(presence.card())) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        awake.acquire()
        presence.arrived(this, intent)
        // If Android has to end Welle all the same, it starts the service again as soon as it can.
        return START_STICKY
    }

    private fun toForeground(card: Notification): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(PlayerCard.ID, card, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else startForeground(PlayerCard.ID, card)
            return true
        } catch (e: IllegalStateException) {
            // From Android 12 on, when Welle was not on the screen and nobody pressed anything.
            Log.w("Welle", "The radio may not start now: $e")
        } catch (e: SecurityException) {
            Log.w("Welle", "The radio may not start: $e")
        }
        return false
    }

    /** Ends the service, unless another order is on its way to it. */
    @Suppress("DEPRECATION")
    fun leave() {
        awake.release()
        stopForeground(true)
        stopSelf(lastStart)
    }

    override fun onDestroy() {
        if (awake.isHeld) awake.release()
        presence.lost(this)
        super.onDestroy()
    }
}
