package me.ri3d.welle.system

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import me.ri3d.welle.data.Loop

/** The sound as Android shares it out among the apps. */
class SystemFocus(context: Context, private val loop: Loop) : AudioFocus {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** The request that was granted last. */
    private var claim: Claim? = null

    override var focus = Focus.GONE
        private set
    override var listener: ((Focus) -> Unit)? = null

    /** Android does not say whose music it is. While we may be heard it could be ours. */
    override val othersPlay get() = (focus == Focus.GONE || focus == Focus.BRIEFLY_SILENT) && audio.isMusicActive

    override fun request(): Boolean {
        if (focus == Focus.FULL || focus == Focus.BRIEFLY_QUIET) return true
        val new = if (Build.VERSION.SDK_INT >= 26) ModernClaim() else OldClaim()
        // After a refusal the old claim stays, because it may still get the sound back.
        if (!new.ask()) return false
        claim?.drop()
        claim = new
        focus = Focus.FULL
        return true
    }

    override fun release() {
        claim?.drop()
        claim = null
        focus = Focus.GONE
    }

    private fun changed(change: Int) {
        focus = when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> Focus.FULL
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> Focus.BRIEFLY_QUIET
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> Focus.BRIEFLY_SILENT
            // Older versions of Android would give the sound back when the other app ends, perhaps hours later.
            AudioManager.AUDIOFOCUS_LOSS -> return release().also { listener?.invoke(Focus.GONE) }
            else -> return
        }
        listener?.invoke(focus)
    }

    /**
     * One request. Each has a listener of its own: what Android still has to say about an earlier one must not be taken for
     * news about this one.
     */
    private abstract inner class Claim : AudioManager.OnAudioFocusChangeListener {
        abstract fun ask(): Boolean
        abstract fun drop()

        override fun onAudioFocusChange(change: Int) = loop.post { if (claim === this) changed(change) }
    }

    @Suppress("DEPRECATION")
    private inner class OldClaim : Claim() {
        override fun ask() = audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        override fun drop() {
            audio.abandonAudioFocus(this)
        }
    }

    @TargetApi(26)
    private inner class ModernClaim : Claim() {
        private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
            )
            // Otherwise Android turns us down by itself and says nothing. With this it leaves it to us, whatever we do then.
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(this)
            .build()

        override fun ask() = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

        override fun drop() {
            audio.abandonAudioFocusRequest(request)
        }
    }
}
