package me.ri3d.welle.look

import me.ri3d.welle.data.Loop
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** A main thread whose clock only moves when a test turns it. */
class HandLoop : Loop {
    private class Task(val at: Long, val action: () -> Unit)

    private val tasks = ArrayList<Task>()
    override var now = 0L

    /** Milliseconds until something happens, or null when nothing will. */
    val next: Long? get() = tasks.minOfOrNull { it.at - now }

    override fun post(action: () -> Unit) {
        later(0, action)
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + ms, action)
        tasks += task
        return { tasks -= task }
    }

    fun turn(ms: Long = 0) {
        val end = now + ms
        while (true) {
            val task = tasks.filter { it.at <= end }.minByOrNull { it.at } ?: break
            tasks -= task
            now = maxOf(now, task.at)
            task.action()
        }
        now = end
    }
}

/** Milliseconds since 1970 for "2026-06-21 02:43" in universal time. */
fun utc(text: String): Long =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(text)!!.time
