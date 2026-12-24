package me.ri3d.welle.audio

import android.annotation.TargetApi
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log

/** Android's way to the ear, an AudioTrack. */
internal class TrackSpeaker private constructor(
    private val track: AudioTrack,
    override val rate: Int,
    override val size: Int,
) : Speaker {
    private val position = PlayedFrames()

    override val lag = latencyMs() * rate / 1000

    override val played get() = position.read(track.playbackHeadPosition)

    @Suppress("DEPRECATION")
    override fun gain(gain: Float) {
        if (Build.VERSION.SDK_INT >= 21) track.setVolume(gain) else track.setStereoVolume(gain, gain)
    }

    override fun play() = track.play()

    override fun pause() = track.pause()

    override fun finish() = track.stop()

    override fun write(pcm: ShortArray, from: Int, frames: Int): Int {
        val samples = track.write(pcm, 2 * from, 2 * frames)
        return if (samples < 0) samples else samples / 2
    }

    override fun release() = track.release()

    /** How long the sound takes after it has left the track. Android knows, but does not say so officially. */
    private fun latencyMs(): Int = try {
        val all = AudioTrack::class.java.getMethod("getLatency").invoke(track) as Int
        (all - size * 1000 / rate).coerceIn(0, 500)
    } catch (e: Exception) {
        40
    }

    companion object {
        /** Null if Android has none to give at the moment. */
        fun open(rate: Int, bufferMs: Int): Speaker? = try {
            val least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val bytes = maxOf(least, bufferMs * rate / 1000 * 4)
            val track = if (Build.VERSION.SDK_INT >= 21) Since21.track(rate, bytes) else track(rate, bytes)
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                TrackSpeaker(track, rate, if (Build.VERSION.SDK_INT >= 23) track.bufferSizeInFrames else bytes / 4)
            } else {
                track.release()
                null
            }
        } catch (e: RuntimeException) {
            Log.w("Welle", "No speaker: $e")
            null
        }

        @Suppress("DEPRECATION")
        private fun track(rate: Int, bytes: Int) = AudioTrack(
            AudioManager.STREAM_MUSIC, rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT, bytes, AudioTrack.MODE_STREAM,
        )
    }

    @TargetApi(21)
    private object Since21 {
        fun track(rate: Int, bytes: Int) = AudioTrack(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
            AudioFormat.Builder()
                .setSampleRate(rate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build(),
            bytes, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE,
        )
    }
}
