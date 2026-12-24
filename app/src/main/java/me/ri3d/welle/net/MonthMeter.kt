package me.ri3d.welle.net

import android.content.SharedPreferences
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Prefs
import java.util.Calendar
import java.util.GregorianCalendar

/**
 * Counts the data of each month and keeps it in [store], which must be a file of its own. What was counted is written
 * now and then only; [flush] writes the rest.
 *
 * [now] is the time since 1970. It may be wrong for a while: months only change when the time can be right.
 */
class MonthMeter(private val prefs: Prefs, private val store: SharedPreferences, private val now: () -> Long) : DataMeter {
    private var used = Usage(store.getLong("web", 0), store.getLong("dab", 0))
    private var before = Usage(store.getLong("lastWeb", 0), store.getLong("lastDab", 0))

    /** The month in which the count began, in months since the year 0, or 0 while that is not known. It began on [day]. */
    private var period = store.getInt("period", 0)
    private var day = store.getInt("day", 0)

    private var unsaved = 0L
    private var savedAt = now()

    override val changes = Changes<Usage>()

    init {
        prefs.changes += { if (it == Prefs::dataFromDay.name || it == Prefs::dataLimit.name) changes.tell(month) }
    }

    override val month: Usage
        get() {
            turn()
            return used
        }

    override val lastMonth: Usage
        get() {
            turn()
            return before
        }

    override val since: Long
        get() {
            turn()
            return if (period != 0) start(period, day) else start(periodAt(now(), prefs.dataFromDay), prefs.dataFromDay)
        }

    override val isOver: Boolean get() = prefs.dataLimit > 0 && month.total >= prefs.dataLimit * 1_000_000L

    override fun add(bytes: Long, forDab: Boolean) {
        if (bytes <= 0) return
        turn()
        used = if (forDab) used.copy(dab = used.dab + bytes) else used.copy(web = used.web + bytes)
        unsaved += bytes
        // A clock that jumps is a reason to write, too.
        if (unsaved >= WRITE_BYTES || Math.abs(now() - savedAt) >= WRITE_MS) save()
        changes.tell(used)
    }

    /** Writes what was counted since the last time, for example because the radio stops. */
    fun flush() {
        if (unsaved > 0) save()
    }

    /** Starts a new month when it is time for that. */
    private fun turn() {
        val time = now()
        if (!canBeNow(time)) return
        val first = prefs.dataFromDay
        if (period != 0) {
            val current = periodAt(time, day)
            if (current > period) {
                // After a longer break there is nothing to tell about the month before.
                before = if (current == period + 1) used else Usage()
                used = Usage()
            } else if (day == first && current >= period - 1) {
                // One less: the clock was a little ahead when this month began. Even less: it was wrong then.
                return
            }
        }
        period = periodAt(time, first)
        day = first
        save()
    }

    private fun save() {
        store.edit()
            .putLong("web", used.web).putLong("dab", used.dab)
            .putLong("lastWeb", before.web).putLong("lastDab", before.dab)
            .putInt("period", period).putInt("day", day)
            .apply()
        unsaved = 0
        savedAt = now()
    }

    private companion object {
        const val WRITE_BYTES = 5_000_000L
        const val WRITE_MS = 120_000L

        /** The month in which the one that starts on [day] began, seen from [time]. */
        fun periodAt(time: Long, day: Int): Int {
            val date = GregorianCalendar()
            date.timeInMillis = time
            val month = date[Calendar.YEAR] * 12 + date[Calendar.MONTH]
            return if (date[Calendar.DAY_OF_MONTH] < day) month - 1 else month
        }

        /** Midnight at the beginning of that day, here. */
        fun start(period: Int, day: Int): Long = GregorianCalendar(period / 12, period % 12, day).timeInMillis
    }
}
