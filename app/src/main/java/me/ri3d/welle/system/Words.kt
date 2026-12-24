package me.ri3d.welle.system

import android.content.res.Resources
import me.ri3d.welle.R
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.Status

/** A text of the app, with the number or name that belongs in it. */
internal data class Words(val id: Int, val detail: Any? = null) {
    fun read(texts: Resources): String = if (detail == null) texts.getString(id) else texts.getString(id, detail)
}

/** The radio is silent because of the adapter, and not because of the station or another app. */
internal val RadioState.lacksAdapter
    get() = on && !overInternet && tuner != TunerState.READY &&
        status != Status.NONE && status != Status.GOING_ONLINE && status != Status.MUTED

/** What the radio does, or why it is silent. Null while the station itself has the word, and when the radio is just off. */
internal fun RadioState.words(): Words? {
    val news = traffic
    return when {
        news != null -> Words(R.string.system_traffic_line, news.name)
        scan.phase == ScanPhase.RUNNING -> Words(R.string.system_scanning, scan.percent)
        lacksAdapter -> Words(
            when (tuner) {
                TunerState.ASKING -> R.string.system_allow
                TunerState.DENIED -> R.string.system_denied
                TunerState.UNSUPPORTED -> R.string.system_unsupported
                TunerState.STARTING -> R.string.system_starting
                TunerState.LOST -> R.string.system_unplugged
                TunerState.NONE, TunerState.READY -> R.string.system_no_adapter
            },
        )
        station == null -> Words(R.string.system_no_stations)
        else -> when (status) {
            Status.NONE -> null
            Status.MUTED -> Words(R.string.system_muted)
            Status.TUNING -> Words(R.string.system_tuning)
            Status.NO_SIGNAL, Status.NO_SIGNAL_NO_DATA -> Words(R.string.system_no_signal)
            Status.GOING_ONLINE -> Words(R.string.system_going_online)
            Status.CONNECTING -> Words(R.string.system_connecting)
            Status.BUFFERING -> Words(R.string.system_buffering, percent)
            Status.RECONNECTING -> Words(R.string.system_reconnecting)
            Status.NO_ANSWER -> Words(R.string.system_no_answer)
            Status.UNPLAYABLE -> Words(R.string.system_unplayable)
            Status.DATA_USED_UP -> Words(R.string.system_data_used)
            Status.PAUSED -> Words(R.string.system_paused)
        }
    }
}
