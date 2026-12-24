package me.ri3d.welle.net

import android.util.Log
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Station
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

/**
 * Hybrid radio: finds the internet streams and the logos of DAB stations where their broadcasters publish them.
 *
 * [quality] tells how much data a stream may need at this moment. In [cache] lie the answers of the last weeks.
 */
class RadioDns(
    http: Http,
    private val names: Names,
    private val loop: Loop,
    cache: File,
    private val quality: () -> Quality,
    now: () -> Long = System::currentTimeMillis,
    parser: () -> XmlPullParser = { XmlPullParserFactory.newInstance().newPullParser() },
    private val work: Executor = workers("RadioDNS"),
) : OnlineStations {
    private class Answer(val streams: List<StreamLink>, val until: Long)

    private val broadcasters = Broadcasters(http, names, cache, now, parser)
    private val answers = HashMap<String, Answer>()
    private val waiting = HashMap<String, MutableList<(String?) -> Unit>>()

    override fun address(station: Station, done: (String?) -> Unit) {
        val answer = answers[station.id]
        if (answer != null && loop.now < answer.until) return done(choose(answer.streams))
        waiting[station.id]?.let {
            it += done
            return
        }
        waiting[station.id] = mutableListOf(done)
        work.execute { look(station) }
    }

    /** The logos of a DAB station, the most suitable first. Blocks. */
    @Throws(IOException::class)
    fun logos(station: Station): List<LogoLink> = broadcasters.ask(station)?.logos.orEmpty()

    /** Whether anybody answers at all. Blocks, and for some seconds if nobody does. */
    fun isOnline(): Boolean = try {
        names.alias("radiodns.org")
        true
    } catch (e: Names.Silence) {
        false
    } catch (e: IOException) {
        true
    }

    private fun look(station: Station) {
        try {
            val known = broadcasters.recall(station)
            // An old address nearly always still works, and nobody wants to wait for a new one in silence.
            if (known?.info != null || known?.isRecent == true) tell(station, known.info)
            if (known?.isRecent != true) tell(station, broadcasters.ask(station))
        } catch (e: Exception) {
            Log.w("Welle", "No answer about ${station.name}: $e")
            loop.post { finish(station, emptyList()) }
        }
    }

    private fun tell(station: Station, info: ServiceInfo?) = loop.post {
        val streams = info?.streams.orEmpty()
        answers[station.id] = Answer(streams, loop.now + REMEMBERED_MS)
        finish(station, streams)
    }

    private fun finish(station: Station, streams: List<StreamLink>) {
        waiting.remove(station.id)?.forEach { it(choose(streams)) }
    }

    private fun choose(streams: List<StreamLink>): String? = StreamLink.choose(streams, quality())?.url

    private companion object {
        /** After that the cache on disk knows whether it is time to ask again. */
        const val REMEMBERED_MS = 6 * 3_600_000L
    }
}
