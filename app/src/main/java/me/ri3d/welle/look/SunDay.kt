package me.ri3d.welle.look

import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A place on the earth in degrees. North and east are positive. */
internal data class Position(val latitude: Double, val longitude: Double)

/** A day as the sun makes it: from midnight to midnight, with its highest point in the middle. */
internal class SunDay(
    /** The sun is at its highest, in milliseconds since 1970. */
    val noon: Long,
    /** How long the sun is up before and after [noon]: 0 if it does not rise at all, [HALF_DAY] if it does not set. */
    val half: Long,
) {
    companion object {
        const val HALF_DAY = 12 * 3_600_000L
        private const val DAY = 2 * HALF_DAY

        /** Noon on the first of January 2000, from which astronomers count the days. */
        private const val EPOCH = 946_728_000_000L

        /** The edge of the sun shows a little before its middle rises, and the air lifts it a bit more. */
        private const val HORIZON = -0.833
        private const val TILT = 23.4397

        /** The day a moment belongs to at some place, by the usual sunrise equation. It is right to a few minutes. */
        fun at(moment: Long, place: Position): SunDay {
            var number = floor((moment - EPOCH).toDouble() / DAY + place.longitude / 360) - 1
            while (true) {
                val day = day(number, place)
                if (moment < day.noon + HALF_DAY) return day
                number++
            }
        }

        /** The day for a clock nobody set, whose date means nothing: the sun is up from 7 to 19 o'clock. */
        fun byClock(moment: Long, zone: TimeZone): SunDay {
            val offset = zone.getOffset(moment)
            val hour = DAY / 24
            val noon = (moment + offset - hour).floorDiv(DAY) * DAY + 13 * hour
            return SunDay(noon - offset, 6 * hour)
        }

        private fun day(number: Double, place: Position): SunDay {
            val middle = number - place.longitude / 360
            val anomaly = 357.5291 + 0.98560028 * middle
            val center = 1.9148 * sine(anomaly) + 0.02 * sine(2 * anomaly) + 0.0003 * sine(3 * anomaly)
            val along = anomaly + center + 180 + 102.9372
            val noon = middle + 0.0053 * sine(anomaly) - 0.0069 * sine(2 * along)
            val height = asin(sine(along) * sine(TILT))
            val angle = (sine(HORIZON) - sine(place.latitude) * sin(height)) / (cosine(place.latitude) * cos(height))
            val half = when {
                angle >= 1 -> 0L
                angle <= -1 -> HALF_DAY
                else -> (acos(angle) / (2 * PI) * DAY).toLong()
            }
            return SunDay(EPOCH + (noon * DAY).toLong(), half)
        }

        private fun sine(degrees: Double) = sin(degrees * PI / 180)
        private fun cosine(degrees: Double) = cos(degrees * PI / 180)
    }
}
