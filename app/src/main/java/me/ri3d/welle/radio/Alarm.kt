package me.ri3d.welle.radio

import me.ri3d.welle.data.Loop

/** One thing to do later. Setting it again forgets what it was set to before. */
internal class Alarm(private val loop: Loop, private val step: (() -> Unit) -> Unit) {
    private var cancel: (() -> Unit)? = null

    val isSet get() = cancel != null

    fun set(ms: Long, action: () -> Unit) {
        stop()
        cancel = loop.later(ms) {
            cancel = null
            step(action)
        }
    }

    fun stop() {
        cancel?.invoke()
        cancel = null
    }
}
