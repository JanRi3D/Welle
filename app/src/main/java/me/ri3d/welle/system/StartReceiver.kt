package me.ri3d.welle.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/** Learns that the car radio was switched on, or that Welle was updated. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> ServiceLink.presence.updated()
            Intent.ACTION_BOOT_COMPLETED -> if (isBoot()) ServiceLink.presence.carStarted(context, byBoot = true)
            "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON" ->
                ServiceLink.presence.carStarted(context, byBoot = true)
        }
    }

    /** From Android 15 on an app is told of the boot also when it is used for the first time, or again after it was stopped in the settings. */
    private fun isBoot() = Build.VERSION.SDK_INT < 35 || SystemClock.elapsedRealtime() < 10 * 60_000
}
