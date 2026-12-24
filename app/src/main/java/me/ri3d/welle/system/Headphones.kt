package me.ri3d.welle.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager

/** Tells when headphones or a Bluetooth speaker are [gone]. The sound would go on from the loudspeaker of the device. */
internal class Headphones(context: Context, private val gone: () -> Unit) : BroadcastReceiver() {
    init {
        context.registerReceiver(this, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }

    override fun onReceive(context: Context, intent: Intent) = gone()
}
