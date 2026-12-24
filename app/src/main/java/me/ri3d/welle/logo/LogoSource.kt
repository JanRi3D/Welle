package me.ri3d.welle.logo

import me.ri3d.welle.data.Station
import me.ri3d.welle.net.Bounded
import me.ri3d.welle.net.Http
import me.ri3d.welle.net.Names
import me.ri3d.welle.net.RadioDns
import java.io.IOException

/**
 * Finds logos where they are published: those of DAB stations at their broadcasters, those of web stations at the
 * address that came with the station. Blocks.
 */
internal class LogoSource(private val dns: RadioDns, private val http: Http, private val pauseMs: Long = 5_000) {
    /**
     * Shows pictures of a station to [use], the most suitable first, until it says that one is good. False when none is.
     * Without a network it waits for a while, because it may be back after the tunnel, and then throws [Names.Silence].
     */
    @Throws(IOException::class)
    fun find(station: Station, use: (ByteArray) -> Boolean): Boolean {
        var isSecondTry = false
        var silences = 0
        while (true) {
            val isOnline = try {
                return look(station, use)
            } catch (e: Names.Silence) {
                false
            } catch (e: IOException) {
                // Any connection can break once. The second time it is the server and not the network.
                dns.isOnline().also { if (it && isSecondTry) throw e }
            }
            if (isOnline) isSecondTry = true else if (++silences == PATIENCE) throw Names.Silence()
            Thread.sleep(if (isOnline) pauseMs / 5 else pauseMs)
        }
    }

    private fun look(station: Station, use: (ByteArray) -> Boolean): Boolean {
        val addresses = if (station.isWeb) listOf(station.icon).filter { it.isNotEmpty() } else dns.logos(station).map { it.url }
        var trouble: IOException? = null
        for (address in addresses) {
            try {
                if (use(load(address) ?: continue)) return true
            } catch (e: IOException) {
                trouble = e
            }
        }
        trouble?.let { throw it }
        return false
    }

    /** Null when the server says that it has nothing there. */
    private fun load(address: String): ByteArray? = http.get(address).use { reply ->
        when (reply.status) {
            in 200..299 -> Bounded(reply.body, MOST_BYTES, LOAD_MS).all()
            // The server is only busy, and may have it the next time.
            408, 429, in 500..599 -> throw IOException("${reply.status}")
            else -> null
        }
    }

    private companion object {
        const val PATIENCE = 3
        const val MOST_BYTES = 3_000_000L
        const val LOAD_MS = 30_000L
    }
}
