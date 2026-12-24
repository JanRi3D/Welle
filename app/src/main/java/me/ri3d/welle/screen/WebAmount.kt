package me.ri3d.welle.screen

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** How much was loaded, for the listener: "412 MB" or "1.1 GB". */
object WebAmount {
    fun of(bytes: Long, locale: Locale): String {
        val megabytes = Math.round(bytes / 1e6)
        return if (megabytes < 1000) "$megabytes MB" else String.format(locale, "%.1f GB", bytes / 1e9)
    }
}

/** The month that data is counted in, which can begin on any [day] of a month with that [name]. */
class WebMonth private constructor(private val begin: Calendar, private val locale: Locale) {
    val day = begin[Calendar.DAY_OF_MONTH]
    val name: String = SimpleDateFormat("LLLL", locale).format(begin.time)

    /** The month before. */
    fun before() = WebMonth((begin.clone() as Calendar).apply { add(Calendar.MONTH, -1) }, locale)

    companion object {
        /** [since] is its first moment, in milliseconds since 1970. */
        fun of(since: Long, locale: Locale) = WebMonth(Calendar.getInstance().apply { timeInMillis = since }, locale)
    }
}
