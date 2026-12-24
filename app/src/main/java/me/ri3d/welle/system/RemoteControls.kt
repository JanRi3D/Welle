@file:Suppress("DEPRECATION")

package me.ri3d.welle.system

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.RemoteControlClient
import android.util.Log
import me.ri3d.welle.data.Loop

/** [MediaControls] before Android 5. What is pressed there arrives as a media button at [MediaButtonReceiver]. */
internal class RemoteControls(private val context: Context, private val loop: Loop) : MediaControls {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val receiver = ComponentName(context, MediaButtonReceiver::class.java)
    @SuppressLint("UnspecifiedImmutableFlag")
    private val client = RemoteControlClient(PendingIntent.getBroadcast(context, 0, Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver), 0))
    private var shown: Bitmap? = null

    /** What is on, for as long as the radio is in use. */
    private var last: OnAir? = null

    override var isShown: Boolean? = null
        private set
    private var stopWaiting: () -> Unit = {}

    init {
        val players = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = heard(intent)
        }
        for (action in ANNOUNCEMENTS) context.registerReceiver(players, IntentFilter(action))?.let(::heard)
        client.setTransportControlFlags(
            RemoteControlClient.FLAG_KEY_MEDIA_PLAY_PAUSE or RemoteControlClient.FLAG_KEY_MEDIA_PLAY or
                RemoteControlClient.FLAG_KEY_MEDIA_PAUSE or RemoteControlClient.FLAG_KEY_MEDIA_STOP or
                RemoteControlClient.FLAG_KEY_MEDIA_NEXT or RemoteControlClient.FLAG_KEY_MEDIA_PREVIOUS,
        )
    }

    override fun begin() {
        // The buttons go to whoever asked last, and keep doing so after the end.
        audio.registerMediaButtonEventReceiver(receiver)
        audio.registerRemoteControlClient(client)
    }

    override fun show(onAir: OnAir, picture: Bitmap?) {
        val editor = client.editMetadata(false)
            .putString(MediaMetadataRetriever.METADATA_KEY_TITLE, onAir.title)
            .putString(MediaMetadataRetriever.METADATA_KEY_ARTIST, onAir.artist)
        if (picture !== shown) {
            shown = picture
            // A copy, because the client destroys a picture as soon as it gets the next one.
            editor.putBitmap(RemoteControlClient.MetadataEditor.BITMAP_KEY_ARTWORK, picture?.copy(Bitmap.Config.ARGB_8888, false))
        }
        editor.apply()
        client.setPlaybackState(
            if (onAir.isWaiting) RemoteControlClient.PLAYSTATE_BUFFERING
            else if (onAir.isOn) RemoteControlClient.PLAYSTATE_PLAYING
            else RemoteControlClient.PLAYSTATE_PAUSED,
        )
        last = onAir
        // The player that has just taken the sound tells that itself, and launchers should go on showing it.
        if (onAir.isMuted) return announceLater()
        stopWaiting()
        if (onAir.isHeard || isShown != false) announce(onAir, onAir.isOn)
    }

    override fun end() {
        client.setPlaybackState(RemoteControlClient.PLAYSTATE_STOPPED)
        audio.unregisterRemoteControlClient(client)
        stopWaiting()
        last?.let { if (isShown != false) announce(it, false) }
        last = null
    }

    /**
     * The way in which Android's first player told everybody what it played. The launchers of old car radios, OpenDashboard among them,
     * learn it from nothing else. It stays, so that a launcher that starts later knows it, too.
     */
    private fun announce(onAir: OnAir, isOn: Boolean) {
        for (action in ANNOUNCEMENTS) {
            val intent = Intent(action)
                .putExtra("package", context.packageName)
                .putExtra("track", onAir.title)
                .putExtra("artist", onAir.artist)
                .putExtra("album", "")
                .putExtra("playing", isOn)
            try {
                context.sendStickyBroadcast(intent)
            } catch (e: RuntimeException) {
                Log.w("Welle", "The launcher does not get to know what plays: $e")
            }
        }
    }

    /** A player has told what it plays, or Welle itself has. */
    private fun heard(announcement: Intent) {
        var plays = true
        isShown = try {
            plays = announcement.getBooleanExtra("playing", true)
            announcement.getStringExtra("package") == context.packageName
        } catch (e: RuntimeException) {
            // Something else in the extras is of a class that only the other player knows.
            false
        }
        // The one that has just lost the sound to the radio says that it is silent now. Launchers would go on showing that.
        // But others say the same shortly before they begin to play.
        if (isShown == false && !plays) announceLater()
    }

    /** Tells what is on after a moment, unless another player is heard by then. */
    private fun announceLater() {
        stopWaiting()
        stopWaiting = loop.later(MOMENT_MS) { last?.let { if (it.isHeard || isShown != false) announce(it, it.isOn) } }
    }

    override fun dress(card: Notification.Builder, onAir: OnAir) = Unit

    private companion object {
        const val MOMENT_MS = 1_000L
        val ANNOUNCEMENTS = listOf("com.android.music.metachanged", "com.android.music.playstatechanged")
    }
}
