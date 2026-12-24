package me.ri3d.welle.radio

import me.ri3d.welle.audio.Player
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.system.AudioFocus
import me.ri3d.welle.system.Focus

/** How loud the radio is: what the listener set, and what other apps leave of it. */
internal class Voice(
    private val prefs: Prefs,
    private val player: Player,
    private val focus: AudioFocus,
    private val retry: Alarm,
    /** What was refused at first is there now. */
    private val granted: () -> Unit,
) {
    private var wanted = false
    private var refused = false
    private var has = Focus.GONE

    val othersPlay get() = focus.othersPlay

    /** Another app took the sound for good. */
    val isTaken get() = wanted && !refused && has == Focus.GONE

    /** Another app or a phone call leaves nothing of the sound, and nobody knows for how long. */
    val isSilenced get() = wanted && (refused || has == Focus.GONE || has == Focus.BRIEFLY_SILENT)

    val isMuted
        get() = isSilenced || wanted && has == Focus.BRIEFLY_QUIET && prefs.muteForOthers

    /** Asks for the sound, unless someone only speaks for a moment: asking then would cut them off. */
    fun ask(): Boolean {
        if (!wanted || refused || has == Focus.GONE || has == Focus.BRIEFLY_SILENT) {
            wanted = true
            refused = !focus.request()
            if (refused) {
                // After a phone call nobody tells that the sound is free again.
                retry.set(ASK_AGAIN_MS) { if (ask()) granted() }
            } else {
                has = Focus.FULL
                retry.stop()
            }
        }
        apply()
        return !refused
    }

    fun release() {
        if (!wanted) return
        wanted = false
        refused = false
        has = Focus.GONE
        retry.stop()
        focus.release()
    }

    /** Another app took some of the sound, or gave it back. False if that is nothing new. */
    fun changed(now: Focus): Boolean {
        if (!wanted || now == has && !refused || refused && now != Focus.FULL) return false
        refused = false
        retry.stop()
        has = now
        apply()
        return true
    }

    fun apply() {
        val share = when {
            isMuted -> 0
            wanted && has == Focus.BRIEFLY_QUIET -> prefs.volumeForOthers
            else -> 100
        }
        player.volume = prefs.volume * share / 10_000f
    }

    private companion object {
        const val ASK_AGAIN_MS = 10_000L
    }
}
