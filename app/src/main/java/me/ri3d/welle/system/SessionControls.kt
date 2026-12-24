package me.ri3d.welle.system

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.KeyEvent
import me.ri3d.welle.MainActivity
import me.ri3d.welle.data.Job

/** [MediaControls] from Android 5 on. */
@TargetApi(21)
internal class SessionControls(private val context: Context, private val listener: MediaControls.Listener) : MediaControls {
    private val session by lazy(::openSession)

    @Suppress("DEPRECATION")
    @SuppressLint("UnspecifiedImmutableFlag")
    private fun openSession() = MediaSession(context, "Welle").apply {
        setCallback(Buttons())
        setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        setSessionActivity(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), Order.TICKET))
        // For the time when the radio is closed.
        val receiver = ComponentName(context, MediaButtonReceiver::class.java)
        if (Build.VERSION.SDK_INT >= 31) setMediaButtonBroadcastReceiver(receiver)
        // Android puts the key into it, so it has to stay open for that.
        else setMediaButtonReceiver(PendingIntent.getBroadcast(context, 0, Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver), 0))
    }

    override fun begin() {
        // A session without anything going on would cost the service its place in the foreground.
        tell(PlaybackState.STATE_BUFFERING)
        session.isActive = true
    }

    override fun show(onAir: OnAir, picture: Bitmap?) {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, onAir.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, onAir.artist)
            // Without an end there is nothing to wind to.
            .putLong(MediaMetadata.METADATA_KEY_DURATION, -1)
        if (picture != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, picture)
        session.setMetadata(metadata.build())
        tell(if (onAir.isWaiting) PlaybackState.STATE_BUFFERING else if (onAir.isOn) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED)
    }

    override fun end() {
        tell(PlaybackState.STATE_STOPPED)
        session.isActive = false
    }

    private fun tell(state: Int) {
        val speed = if (state == PlaybackState.STATE_PLAYING) 1f else 0f
        session.setPlaybackState(PlaybackState.Builder().setActions(ACTIONS).setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, speed).build())
    }

    override fun dress(card: Notification.Builder, onAir: OnAir) {
        val style = Notification.MediaStyle().setMediaSession(session.sessionToken)
        if (onAir.hasButtons) style.setShowActionsInCompactView(0, 1, 2)
        card.setStyle(style)
    }

    private inner class Buttons : MediaSession.Callback() {
        /** All keys end here. What Android does with them waits for a second press, and does not know what the listener assigned. */
        @Suppress("DEPRECATION")
        override fun onMediaButtonEvent(intent: Intent): Boolean {
            val event = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
            return listener.mediaButton(event)
        }

        override fun onPlay() = listener.pressed(Job.PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY)
        override fun onPause() = listener.pressed(Job.PAUSE, KeyEvent.KEYCODE_MEDIA_PAUSE)
        override fun onStop() = listener.pressed(Job.PAUSE, KeyEvent.KEYCODE_MEDIA_STOP)
        override fun onSkipToNext() = listener.pressed(Job.NEXT, KeyEvent.KEYCODE_MEDIA_NEXT)
        override fun onSkipToPrevious() = listener.pressed(Job.PREVIOUS, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    }

    private companion object {
        const val ACTIONS = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
    }
}
