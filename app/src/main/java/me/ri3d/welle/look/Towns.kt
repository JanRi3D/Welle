package me.ri3d.welle.look

import java.util.TimeZone

/** Guesses where a device is from its time zone, for when nobody knows the position. */
internal object Towns {
    /** A town that is typical for the zone, or a place half way to the pole where the clock is right. */
    fun typical(zone: TimeZone, moment: Long): Position {
        val known = KNOWN.lineSequence().map { it.trim().split(' ') }.find { it.size == 3 && it[0] == zone.id }
        if (known != null) return Position(known[1].toDouble(), known[2].toDouble())
        return Position(if (hasSummerInJanuary(zone, moment)) -45.0 else 45.0, zone.rawOffset / 3_600_000.0 * 15)
    }

    /** South of the equator the clocks go forward for the northern winter. */
    private fun hasSummerInJanuary(zone: TimeZone, moment: Long): Boolean {
        val year = 365.2425 * 86_400_000
        val january = (Math.floor(moment / year) * year).toLong() + 14 * 86_400_000L
        return zone.getOffset(january) > zone.getOffset(january + (year / 2).toLong())
    }

    private const val KNOWN = """
        Europe/Berlin 52.5 13.4
        Europe/Vienna 48.2 16.4
        Europe/Zurich 47.4 8.5
        Europe/Vaduz 47.1 9.5
        Europe/Luxembourg 49.6 6.1
        Europe/Brussels 50.8 4.4
        Europe/Amsterdam 52.4 4.9
        Europe/Paris 48.9 2.4
        Europe/Monaco 43.7 7.4
        Europe/London 51.5 -0.1
        Europe/Dublin 53.3 -6.3
        Europe/Lisbon 38.7 -9.1
        Europe/Madrid 40.4 -3.7
        Europe/Andorra 42.5 1.5
        Europe/Gibraltar 36.1 -5.4
        Europe/Rome 41.9 12.5
        Europe/Malta 35.9 14.5
        Europe/Copenhagen 55.7 12.6
        Europe/Oslo 59.9 10.8
        Europe/Stockholm 59.3 18.1
        Europe/Helsinki 60.2 25.0
        Europe/Tallinn 59.4 24.8
        Europe/Riga 57.0 24.1
        Europe/Vilnius 54.7 25.3
        Europe/Warsaw 52.2 21.0
        Europe/Prague 50.1 14.4
        Europe/Bratislava 48.1 17.1
        Europe/Budapest 47.5 19.1
        Europe/Ljubljana 46.1 14.5
        Europe/Zagreb 45.8 16.0
        Europe/Sarajevo 43.9 18.4
        Europe/Belgrade 44.8 20.5
        Europe/Podgorica 42.4 19.3
        Europe/Tirane 41.3 19.8
        Europe/Skopje 42.0 21.4
        Europe/Sofia 42.7 23.3
        Europe/Athens 38.0 23.7
        Europe/Bucharest 44.4 26.1
        Europe/Chisinau 47.0 28.8
        Europe/Kiev 50.4 30.5
        Europe/Kyiv 50.4 30.5
        Europe/Minsk 53.9 27.6
        Europe/Kaliningrad 54.7 20.5
        Europe/Moscow 55.8 37.6
        Europe/Istanbul 41.0 29.0
        Asia/Nicosia 35.2 33.4
        Atlantic/Reykjavik 64.1 -21.9
        Atlantic/Faroe 62.0 -6.8
        Atlantic/Canary 28.1 -15.4
        Atlantic/Madeira 32.6 -16.9
        Atlantic/Azores 37.7 -25.7
        Arctic/Longyearbyen 78.2 15.6
        Africa/Casablanca 33.6 -7.6
        Africa/Algiers 36.8 3.1
        Africa/Tunis 36.8 10.2
        Africa/Cairo 30.0 31.2
        Africa/Lagos 6.5 3.4
        Africa/Nairobi -1.3 36.8
        Africa/Johannesburg -26.2 28.0
        Africa/Windhoek -22.6 17.1
        Asia/Jerusalem 31.8 35.2
        Asia/Beirut 33.9 35.5
        Asia/Riyadh 24.7 46.7
        Asia/Kuwait 29.3 48.0
        Asia/Qatar 25.3 51.5
        Asia/Dubai 25.2 55.3
        Asia/Tehran 35.7 51.4
        Asia/Tbilisi 41.7 44.8
        Asia/Baku 40.4 49.9
        Asia/Almaty 43.3 76.9
        Asia/Karachi 24.9 67.0
        Asia/Kolkata 23.0 78.0
        Asia/Calcutta 23.0 78.0
        Asia/Dhaka 23.7 90.4
        Asia/Bangkok 13.8 100.5
        Asia/Ho_Chi_Minh 10.8 106.7
        Asia/Jakarta -6.2 106.8
        Asia/Kuala_Lumpur 3.2 101.7
        Asia/Singapore 1.3 103.9
        Asia/Manila 14.6 121.0
        Asia/Shanghai 31.2 121.5
        Asia/Hong_Kong 22.3 114.2
        Asia/Taipei 25.0 121.5
        Asia/Seoul 37.6 127.0
        Asia/Tokyo 35.7 139.7
        Australia/Perth -32.0 115.9
        Australia/Darwin -12.5 130.8
        Australia/Adelaide -34.9 138.6
        Australia/Brisbane -27.5 153.0
        Australia/Sydney -33.9 151.2
        Australia/Melbourne -37.8 145.0
        Australia/Hobart -42.9 147.3
        Pacific/Auckland -36.8 174.8
        Pacific/Honolulu 21.3 -157.9
        America/Anchorage 61.2 -149.9
        America/Vancouver 49.3 -123.1
        America/Los_Angeles 34.1 -118.2
        America/Edmonton 53.5 -113.5
        America/Denver 39.7 -105.0
        America/Phoenix 33.4 -112.1
        America/Winnipeg 49.9 -97.1
        America/Chicago 41.9 -87.6
        America/Mexico_City 19.4 -99.1
        America/Toronto 43.7 -79.4
        America/New_York 40.7 -74.0
        America/Halifax 44.6 -63.6
        America/St_Johns 47.6 -52.7
        America/Bogota 4.6 -74.1
        America/Lima -12.0 -77.0
        America/Caracas 10.5 -66.9
        America/Santiago -33.5 -70.7
        America/Sao_Paulo -23.5 -46.6
        America/Buenos_Aires -34.6 -58.4
        America/Argentina/Buenos_Aires -34.6 -58.4
        America/Montevideo -34.9 -56.2
    """
}
