package me.ri3d.welle.system

import android.view.KeyEvent
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Job

/** The buttons on the steering wheel. Which one does what is up to the listener. For the main thread. */
interface Wheel {
    /** Tells when a button got another job. */
    val changes: Changes<Wheel>

    /** The key code of the button for a job, or null when it has none. */
    fun keyFor(job: Job): Int?

    /** One button does one job: if it had another before, that one has none now. Null takes the button away. */
    fun assign(job: Job, key: Int?)

    /** Next and previous change places, for wheels that have them the wrong way round. */
    fun swap()

    /** The job of a key event, or null when it has none. */
    fun jobOf(event: KeyEvent): Job?

    /** While set, every button, also those that arrive as media buttons or broadcasts, is told here and does nothing else. */
    var learner: ((key: Int) -> Unit)?
}
