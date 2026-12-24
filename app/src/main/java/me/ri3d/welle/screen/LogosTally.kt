package me.ri3d.welle.screen

import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.LogoNote

/** How far the download of the logos is, or how the last one ended: [done] of [total] stations, with [logos] for them. */
internal class LogosTally(val state: State, val done: Int, val total: Int, val logos: Int) {
    enum class State {
        /** There are no stations. */
        EMPTY,

        /** There was no download for these stations. [done] counts those that have a logo. */
        RESTING,
        RUNNING,

        /** Every station had its turn, or the listener stopped it. */
        ENDED,

        /** The connection went away before all stations had their turn. */
        BROKEN_OFF,

        /** The connection was missing from the start. */
        NO_ANSWER,
    }

    /** The filled part of the bar, 0 to 1. */
    val part get() = if (total == 0) 0f else done.toFloat() / total

    companion object {
        /** For this many [stations]. [withLogo] has the ids of those with a logo; [isStopped] when the listener ended the last download. */
        fun of(load: LogoLoad, stations: Int, withLogo: Set<String>, isStopped: Boolean): LogosTally {
            val state = when {
                stations == 0 -> State.EMPTY
                load.running -> State.RUNNING
                // After a scan the result of an older download says nothing any more.
                load.total != stations || isStopped && load.done == 0 -> State.RESTING
                isStopped || load.done == load.total -> State.ENDED
                load.done > 0 -> State.BROKEN_OFF
                else -> State.NO_ANSWER
            }
            return when (state) {
                State.EMPTY, State.RESTING -> LogosTally(state, withLogo.size, stations, withLogo.size)
                State.RUNNING -> LogosTally(state, load.done, load.total, load.logos)
                // Counted anew, because the listener may have changed some since.
                else -> LogosTally(state, load.done, load.total, load.notes.keys.count { it in withLogo })
            }
        }

        /** What to write under the name of a station. */
        fun note(load: LogoLoad, id: String, hasLogo: Boolean): LogoNote {
            val note = load.notes[id]
            return when {
                note == LogoNote.WAITING -> LogoNote.WAITING
                hasLogo -> LogoNote.SET
                note == null || note == LogoNote.NONE -> LogoNote.NONE
                else -> LogoNote.NOT_FOUND
            }
        }
    }
}
