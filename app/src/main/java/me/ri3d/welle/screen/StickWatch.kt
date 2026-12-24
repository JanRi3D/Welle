package me.ri3d.welle.screen

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/** Tells a page when a stick or a memory card comes or goes. */
internal class StickWatch(private val changed: () -> Unit) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = changed()

    // Nobody but the system can send what it hears.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    fun start(context: Context) {
        val news = IntentFilter()
        for (action in listOf(Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL)) {
            news.addAction(action)
        }
        news.addDataScheme("file")
        context.registerReceiver(this, news)
    }

    fun stop(context: Context) = context.unregisterReceiver(this)
}
