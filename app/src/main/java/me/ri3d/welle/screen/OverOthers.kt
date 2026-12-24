package me.ri3d.welle.screen

import android.annotation.TargetApi
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import me.ri3d.welle.ui.Host

/** Whether Welle may show something over other apps. From Android 6 on the listener has to allow that. */
internal fun Host.mayCover() = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(activity)

/** Whether Welle can come to the front when Android has started. From Android 10 on that takes the same permission. */
internal fun Host.mayComeUp() = Build.VERSION.SDK_INT < 29 || mayCover()

/** Opens the page of the system where the listener can allow it. False if there is none. */
@TargetApi(23)
internal fun Host.askToCover(): Boolean = try {
    activity.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + activity.packageName)))
    true
} catch (e: RuntimeException) {
    // Some car radios have no such page, others do not let apps open it.
    Log.w("Welle", "Cannot ask to show over other apps: $e")
    false
}
