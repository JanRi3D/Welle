package me.ri3d.welle.screen

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Names backups by their day, as one would say it: "Today, 14:12", "Yesterday, 18:40", "12 December",
 * and with the year if that is another one.
 *
 * [patterns] are those four in the language of the listener, with "HH:mm" for the time.
 */
internal class BackupDates(private val patterns: Array<String>, private val locale: Locale, private val is24Hour: Boolean, private val now: Long) {
    /** The name gets the time, too, if one of the [others] was made on the same day. */
    fun name(at: Long, others: List<Long> = emptyList()): String {
        val pattern = pattern(at)
        val day = day(at)
        val isAlone = others.none { it != at && day(it).isSameDay(day) }
        return write(at, if (isAlone || TIME in pattern) pattern else "$pattern, $TIME")
    }

    private fun pattern(at: Long): String {
        val then = day(at)
        val today = day(now)
        val yesterday = day(now).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return patterns[if (then.isSameDay(today)) 0 else if (then.isSameDay(yesterday)) 1 else if (then[Calendar.YEAR] == today[Calendar.YEAR]) 2 else 3]
    }

    private fun day(at: Long) = Calendar.getInstance().apply { timeInMillis = at }
    private fun Calendar.isSameDay(other: Calendar) = this[Calendar.YEAR] == other[Calendar.YEAR] && this[Calendar.DAY_OF_YEAR] == other[Calendar.DAY_OF_YEAR]

    private fun write(at: Long, pattern: String): String =
        SimpleDateFormat(if (is24Hour) pattern else pattern.replace(TIME, TWELVE_HOURS), locale).format(Date(at))

    private companion object {
        const val TIME = "HH:mm"

        /** No line ends within it. */
        const val TWELVE_HOURS = "h:mm\u00a0a"
    }
}
