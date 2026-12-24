package me.ri3d.welle.net

import me.ri3d.welle.data.Quality

/** Bit rates in kbps: which one fits, and what stations write about theirs. */
internal object Rates {
    private val usual = intArrayOf(16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val number = Regex("(?<!\\d)\\d{2,3}(?!\\d)")
    private val digits = Regex("\\d+")

    /** The highest for a quality, or the lowest of all if they are all higher. */
    fun choose(offered: Collection<Int>, quality: Quality): Int {
        val limit = when (quality) {
            // HLS counts the packing as well, so what is meant as 64 can say 75.
            Quality.LOW -> 78
            Quality.MEDIUM -> 155
            Quality.BEST -> Int.MAX_VALUE
        }
        return offered.filter { it <= limit }.maxOrNull() ?: offered.min()
    }

    /** What a name like "live-128.mp3" says. */
    fun of(name: String): Int? = number.findAll(name).map { it.value.toInt() }.lastOrNull { it in usual }

    /** What the server says. Some write "128", some "128, 128" and some "128000". */
    fun of(headers: Map<String, String>): Int? {
        val text = headers["icy-br"] ?: headers["ice-audio-info"]?.substringAfter("bitrate=", "")
        val rate = text?.let(digits::find)?.value?.toIntOrNull() ?: return null
        return (if (rate > 2000) rate / 1000 else rate).takeIf { it >= 8 }
    }

    /** What a station means that measures something like it. */
    fun round(kbps: Int): Int {
        val near = usual.minByOrNull { Math.abs(it - kbps) }!!
        return if (Math.abs(near - kbps) * 10 <= near) near else kbps
    }
}
