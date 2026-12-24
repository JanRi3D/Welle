package me.ri3d.welle.system

import android.annotation.TargetApi
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

/** What can be asked of [RadioService] with an action: by the notification, by launchers, and by any other app. */
internal enum class Order {
    TOGGLE, NEXT, PREV, PLAY, PAUSE, AUTOSTART;

    private val action = "me.ri3d.welle.$name"

    fun intent(context: Context): Intent = Intent(context, RadioService::class.java).setAction(action)

    /** For others to send in our name. */
    fun ticket(context: Context): PendingIntent =
        if (Build.VERSION.SDK_INT >= 26) foreground(context) else PendingIntent.getService(context, 0, intent(context), TICKET)

    @TargetApi(26)
    private fun foreground(context: Context) = PendingIntent.getForegroundService(context, 0, intent(context), TICKET)

    companion object {
        fun of(intent: Intent) = entries.find { it.action == intent.action }

        /** Nobody else may change what a ticket is for. */
        val TICKET = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
    }
}
