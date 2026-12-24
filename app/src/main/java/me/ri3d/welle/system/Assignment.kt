package me.ri3d.welle.system

import android.view.KeyEvent
import me.ri3d.welle.data.Job

/** Which button does what. It never changes; [with] gives another one. [swapped]: next and previous have changed places. */
internal class Assignment private constructor(private val keys: Map<Job, Int>, private val swapped: Boolean) {
    fun keyFor(job: Job): Int? = keys[place(job)]

    /** The job of a key, or null. A media key does what is written on it unless it was given another job. */
    fun jobOf(key: Int): Job? = (keys.entries.find { it.value == key }?.key ?: USUAL[key])?.let(::place)

    /** The same with another button for a job. A button that had a job before leaves that one without. */
    fun with(job: Job, key: Int?): Assignment {
        val others = keys.filterValues { it != key } - place(job)
        return Assignment(if (key == null) others else others + (place(job) to key), swapped)
    }

    /** For [read]: the key code for each job in their order, 0 for none. */
    override fun toString() = Job.entries.joinToString(",") { (keys[it] ?: 0).toString() }

    private fun place(job: Job) = when {
        !swapped -> job
        job == Job.NEXT -> Job.PREVIOUS
        job == Job.PREVIOUS -> Job.NEXT
        else -> job
    }

    companion object {
        /** Media keys that always work. */
        private val USUAL = mapOf(
            KeyEvent.KEYCODE_MEDIA_NEXT to Job.NEXT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to Job.NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS to Job.PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_REWIND to Job.PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to Job.PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY to Job.PAUSE,
            KeyEvent.KEYCODE_MEDIA_PAUSE to Job.PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP to Job.PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK to Job.PAUSE,
        )

        private val START = mapOf(
            Job.NEXT to KeyEvent.KEYCODE_MEDIA_NEXT,
            Job.PREVIOUS to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            Job.PAUSE to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        )

        /** From what [toString] gave. Whatever cannot be read, such as an empty text, gives the assignment at the start. */
        fun read(text: String, swapped: Boolean): Assignment {
            val codes = text.split(',').map { it.trim().toIntOrNull() ?: return Assignment(START, swapped) }
            val keys = LinkedHashMap<Job, Int>()
            for ((job, key) in Job.entries.zip(codes)) if (KeyWheel.isButton(key) && key !in keys.values) keys[job] = key
            return Assignment(keys, swapped)
        }
    }
}
