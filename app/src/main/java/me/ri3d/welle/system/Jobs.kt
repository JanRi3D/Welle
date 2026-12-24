package me.ri3d.welle.system

import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import me.ri3d.welle.MainActivity
import me.ri3d.welle.Welle
import me.ri3d.welle.data.Job

/** Does the job of a button. With the code of the [key], a play button never pauses and a pause button never plays. */
fun Welle.perform(job: Job, key: Int = KeyEvent.KEYCODE_UNKNOWN) {
    when (job) {
        Job.NEXT -> radio.next()
        Job.PREVIOUS -> radio.previous()
        Job.PAUSE -> when (wheel.wantsSound(key)) {
            true -> radio.play()
            false -> radio.pause()
            null -> radio.toggle()
        }
        Job.BACK -> radio.back()
        Job.KEEP -> radio.state.song(now())?.let(library::keep)
        Job.OPEN -> context.showWelle()
    }
}

/** What a button for [Job.PAUSE] asks for: true for play, false for pause, null for whichever of the two is not the case. */
internal fun Wheel.wantsSound(key: Int): Boolean? = when (key) {
    // The listener gave the job to this very button, so it has to do both.
    keyFor(Job.PAUSE) -> null
    KeyEvent.KEYCODE_MEDIA_PLAY -> true
    KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> false
    else -> null
}

/**
 * Whether a button that no window saw is meant for the radio, and not for another app or the FM radio of the car.
 * [wantsSound] is what [Wheel.wantsSound] says about it.
 */
internal fun isMeant(job: Job, wantsSound: Boolean?, way: Way, isHeard: Boolean, inUse: Boolean, othersPlay: Boolean): Boolean {
    if (isHeard || job == Job.OPEN) return true
    // The rest reaches every app. A media button from the system goes to one only.
    val chosen = way == Way.MEDIA_BUTTON && job == Job.PAUSE
    if (othersPlay && !chosen) return false
    return inUse || job == Job.PAUSE && wantsSound != false
}

/** Brings Welle to the front. Newer versions of Android do not let every app do that; then nothing happens. */
internal fun Context.showWelle() {
    try {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: RuntimeException) {
        Log.w("Welle", "Cannot come to the front: $e")
    }
}
