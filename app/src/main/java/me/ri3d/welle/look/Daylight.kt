package me.ri3d.welle.look

import me.ri3d.welle.data.Daytime

/** The light at one moment: the sky that goes with it, and when to look again. */
internal class Daylight(day: SunDay, moment: Long) {
    val sunIsUp: Boolean

    /** One of [Daytime.NIGHT], [Daytime.DAWN], [Daytime.DAY] and [Daytime.DUSK]. */
    val sky: Daytime

    /** The next moment at which something here changes, or the end of the day if that comes first. */
    val until: Long

    init {
        val half = day.half
        val alwaysUp = half >= SunDay.HALF_DAY
        val time = moment - day.noon
        // Dawn and dusk lie around sunrise and sunset. On very short days and nights they meet at noon and midnight.
        val dawnEnds = minOf(TWILIGHT - half, 0)
        val duskBegins = maxOf(half - TWILIGHT, 0)
        sunIsUp = alwaysUp || time >= -half && time < half
        sky = when {
            alwaysUp -> Daytime.DAY
            half == 0L || time < -half - TWILIGHT || time >= half + TWILIGHT -> Daytime.NIGHT
            time < dawnEnds -> Daytime.DAWN
            time < duskBegins -> Daytime.DAY
            else -> Daytime.DUSK
        }
        val marks = listOf(-half - TWILIGHT, -half, dawnEnds, duskBegins, half, half + TWILIGHT)
        until = day.noon + (marks.filter { it > time && it < SunDay.HALF_DAY }.minOrNull() ?: SunDay.HALF_DAY)
    }

    private companion object {
        const val TWILIGHT = 40 * 60_000L
    }
}
