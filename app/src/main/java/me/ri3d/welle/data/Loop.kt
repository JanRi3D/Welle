package me.ri3d.welle.data

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** The main thread and its clock, so that tests can stand in for both. */
interface Loop {
    /** Milliseconds since the device started; never jumps. */
    val now: Long

    /** Runs something on the main thread, from any thread. */
    fun post(action: () -> Unit)

    /** Runs something later, unless the returned function is called before. */
    fun later(ms: Long, action: () -> Unit): () -> Unit
}

class MainLoop : Loop {
    private val handler = Handler(Looper.getMainLooper())

    override val now get() = SystemClock.elapsedRealtime()

    override fun post(action: () -> Unit) {
        handler.post(action)
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Runnable(action)
        handler.postDelayed(task, ms)
        return { handler.removeCallbacks(task) }
    }
}
