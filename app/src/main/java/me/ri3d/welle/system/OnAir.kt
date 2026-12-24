package me.ri3d.welle.system

import android.content.res.Resources
import me.ri3d.welle.R
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.Status

/** What is on, as the notification bar, the lock screen and Bluetooth displays show it. */
internal data class OnAir(
    /** The station, or what is on instead. */
    val name: String,
    /** What it says, or why it is silent. */
    val text: String,
    val isOn: Boolean,
    /** Another app has the sound. */
    val isMuted: Boolean,
    /** Nothing can be heard yet or at the moment, but it goes on by itself. */
    val isWaiting: Boolean,
    /** There is something to play, pause and skip. */
    val hasButtons: Boolean,
) {
    /** Displays have one large line and one small line, and what is said right now is more of a title than the station. */
    val title get() = text.ifEmpty { name }
    val artist get() = if (text.isEmpty()) "" else name

    val isHeard get() = isOn && !isMuted

    companion object {
        fun of(state: RadioState, texts: Resources): OnAir {
            val news = state.traffic
            val scans = state.scan.phase == ScanPhase.RUNNING
            val status = state.words()?.read(texts)
            return OnAir(
                name = when {
                    news != null -> texts.getString(R.string.system_traffic)
                    scans -> texts.getString(R.string.app_name)
                    else -> state.station?.name ?: texts.getString(R.string.app_name)
                },
                text = when {
                    news != null -> texts.getString(R.string.system_traffic_from, news.name)
                    else -> status ?: state.text?.text.orEmpty()
                },
                isOn = state.plays,
                isMuted = state.status == Status.MUTED,
                isWaiting = scans || state.on && news == null && state.status != Status.NONE,
                hasButtons = state.station != null && !scans,
            )
        }
    }
}
