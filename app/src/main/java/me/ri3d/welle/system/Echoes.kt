package me.ri3d.welle.system

import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Loop

/** The ways a press of a button can arrive. */
internal enum class Way {
    /** A key, in the window of the activity. */
    KEY,

    /** From the system, which has chosen Welle for it. */
    MEDIA_BUTTON,

    /** A media button that an app sends, a launcher for example. It goes from one app to the next until someone uses it. */
    BUTTON_FOR_ALL,

    /** A broadcast for the music app of the head unit, with the command as an extra or as the end of the action. */
    COMMAND,
    COMMAND_ACTION;

    val isBroadcast get() = this == COMMAND || this == COMMAND_ACTION
}

/** Recognises a press that arrives once more on another way, because the head unit sends it as a key and as a broadcast. */
internal class Echoes(private val loop: Loop) {
    private var key = 0
    private var job: Job? = null
    private var way: Way? = null
    private var at = 0L

    /** Tells whether this press was here a moment ago. Then it had the same [key], or another one with the same [job]. */
    fun isEcho(key: Int, job: Job?, way: Way): Boolean {
        val now = loop.now
        val isSame = key == this.key || job != null && job == this.job
        // Two on the same way are two presses, however quickly they follow each other.
        if (isSame && way != this.way && now - at < WITHIN_MS) return true
        this.key = key
        this.job = job
        this.way = way
        at = now
        return false
    }

    private companion object {
        const val WITHIN_MS = 300L
    }
}
