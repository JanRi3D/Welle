package me.ri3d.welle.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager

/** Calls [came] when the device gets a network, for example because the phone in the car has opened its hotspot. */
@Suppress("DEPRECATION")
class NetworkWatch(context: Context, private val came: () -> Unit) {
    private val service = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var isThere = false

    init {
        // Android tells the present state right away, and then every change.
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = look()
        }, IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION))
    }

    private fun look() {
        val now = service.activeNetworkInfo?.isConnected == true
        if (now && !isThere) came()
        isThere = now
    }
}
