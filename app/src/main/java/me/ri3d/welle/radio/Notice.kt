package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState

/** Why the radio screen has a message instead of a station. */
enum class Notice { NO_STATIONS, NO_ADAPTER, SEARCH_OFF, ALLOW_USB, USB_DENIED, UNSUPPORTED, STARTING, UNPLUGGED, NO_WEB;

    companion object {
        /**
         * The message to show, or null when the radio can show a station.
         *
         * [wantsWeb]: the listener asked for web radio instead of the adapter.
         */
        fun of(state: RadioState, hasStations: Boolean, hasWeb: Boolean, wantsWeb: Boolean): Notice? {
            // Whatever can be heard, or will be in a moment, is worth more than any message.
            if (state.overInternet || state.fromMemory || state.status == Status.GOING_ONLINE) return null
            if (wantsWeb && !hasWeb) return NO_WEB
            return when (state.tuner) {
                TunerState.READY -> if (hasStations && state.station != null) null else NO_STATIONS
                TunerState.NONE -> if (state.searched) NO_ADAPTER else SEARCH_OFF
                TunerState.ASKING -> ALLOW_USB
                TunerState.DENIED -> USB_DENIED
                TunerState.UNSUPPORTED -> UNSUPPORTED
                TunerState.STARTING -> STARTING
                TunerState.LOST -> UNPLUGGED
            }
        }
    }
}
