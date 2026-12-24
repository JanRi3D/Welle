package me.ri3d.welle.system

import android.content.ContextWrapper
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** Time goes on only when a test says so. */
internal class HandLoop : Loop {
    private class Task(val at: Long, val action: () -> Unit)

    private val tasks = ArrayList<Task>()
    override var now = 1_000_000L
        private set

    override fun post(action: () -> Unit) {
        later(0, action)
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + ms, action)
        tasks += task
        return { tasks -= task }
    }

    fun pass(ms: Long) {
        val end = now + ms
        while (true) {
            val next = tasks.filter { it.at <= end }.minByOrNull { it.at } ?: break
            tasks -= next
            now = maxOf(now, next.at)
            next.action()
        }
        now = end
    }
}

/** No unit test gets as far as Android itself. */
internal val nowhere = ContextWrapper(null)

internal fun wheel(prefs: Prefs = Prefs(Prefs.Memory()), loop: Loop = HandLoop()) = KeyWheel(nowhere, prefs, loop)

internal fun dab(sid: Int, name: String, missing: Boolean = false) =
    Station(Station.dabId(sid), name, Source.DAB, sid = sid, spots = listOf(Spot(202928, 0x1000, "Berlin")), missing = missing)

internal const val MINUTE = 60_000L
