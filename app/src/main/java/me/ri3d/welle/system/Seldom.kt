package me.ri3d.welle.system

import me.ri3d.welle.data.Loop

/** Does something at most once in [ms] milliseconds, however often it is wanted. The last wish always counts. */
internal class Seldom(private val loop: Loop, private val ms: Long, private val what: () -> Unit) {
    private var last: Long? = null
    private var waits = false

    operator fun invoke() {
        if (waits) return
        val rest = last?.let { it + ms - loop.now } ?: 0
        if (rest <= 0) return act()
        waits = true
        loop.later(rest) {
            waits = false
            act()
        }
    }

    private fun act() {
        last = loop.now
        what()
    }
}
