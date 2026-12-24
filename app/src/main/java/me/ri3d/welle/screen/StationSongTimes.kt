package me.ri3d.welle.screen

import android.text.format.DateFormat
import me.ri3d.welle.R
import me.ri3d.welle.data.Song
import me.ri3d.welle.ui.Kit
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Says when a song was kept: "Today, 14:12", "Yesterday, 18:40" or "12 December", and the year only if
 * it was another one. [today] and [yesterday] have a place for the time, all others are date patterns.
 */
class StationSongTimes(now: Long, private val today: String, private val yesterday: String, day: String, year: String, clock: String, language: Locale) {
    private val day = SimpleDateFormat(day, language)
    private val year = SimpleDateFormat(year, language)
    private val clock = SimpleDateFormat(clock, language)

    /** The beginning of the day before, of this day and of the next one. */
    private val midnights = List(3) { startOfDay(now, it - 1) }
    private val newYear = calendar(now).apply { set(Calendar.DAY_OF_YEAR, 1) }.let { startOfDay(it.timeInMillis, 0) }

    fun of(at: Long): String = when {
        at in midnights[1] until midnights[2] -> today.format(clock.format(Date(at)))
        at in midnights[0] until midnights[1] -> yesterday.format(clock.format(Date(at)))
        at in newYear until midnights[2] -> day.format(Date(at))
        else -> year.format(Date(at))
    }

    /** The songs as a text file, one on each line: "Night Drive – Long Way Home (radioeins, 24 December 2026, 14:05)". */
    fun list(songs: List<Song>): String = songs.joinToString("\n", postfix = "\n") { song ->
        val date = Date(song.at)
        listOf(song.artist, song.title).filter { it.isNotEmpty() }.joinToString(" – ") +
            listOf(song.station, year.format(date), clock.format(date)).filter { it.isNotEmpty() }.joinToString(", ", " (", ")")
    }

    private fun calendar(at: Long) = Calendar.getInstance().apply { timeInMillis = at }

    /** Midnight, some days before or after a moment. Not every day has 24 hours. */
    private fun startOfDay(at: Long, days: Int) = calendar(at).run {
        set(get(Calendar.YEAR), get(Calendar.MONTH), get(Calendar.DAY_OF_MONTH) + days, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
        timeInMillis
    }

    companion object {
        fun of(kit: Kit, now: Long) = StationSongTimes(
            now, kit.text(R.string.stations_today), kit.text(R.string.stations_yesterday), kit.text(R.string.stations_day), kit.text(R.string.stations_day_year),
            if (DateFormat.is24HourFormat(kit.context)) "HH:mm" else "h:mm a",
            // Devices in other languages have the English texts, so their months have to be English, too.
            if (kit.locale.language == Locale.GERMAN.language) Locale.GERMAN else Locale.ENGLISH,
        )
    }
}
