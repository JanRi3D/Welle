package me.ri3d.welle.net

import android.util.Log
import me.ri3d.welle.audio.FrameHeader
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.data.Quality
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CancellationException

/** The server said no. */
internal class Refused(private val status: Int, url: String) : IOException("$status from ${Address.hostOf(url)}") {
    val isGone get() = status == 404 || status == 410
    val isTemporary get() = status >= 500 || status == 429
    val isFinal get() = isGone || status == 403
}

/** There is something at the address, but nothing that could be played. */
internal class NoRadio(message: String) : IOException(message)

/** All of a file has come. A station has no length, whatever way it ends. */
private class FileOver : EOFException("The file is over")

/**
 * Receives one station: finds out where its address leads and what comes from there, and connects again when
 * the connection breaks. All of it happens on the thread that calls [run].
 */
internal class Reception(
    private val url: String,
    private val quality: Quality,
    private val link: Link,
    private val output: Output,
    private val networks: () -> Set<String>,
    isFirst: Boolean,
    private val events: Events,
) {
    interface Events {
        fun connected(info: StreamInfo)
        fun lost()
        fun failed()
    }

    private val patience = Patience(isFirst, link.now)
    private val unwrapper = Unwrapper(::text, ::frame)
    private val hls = HlsReceiver(link, quality, unwrapper, ::take, ::text)

    /** Counts the tries, so that each can go to another server if there are several. */
    private var turn = 0
    private var isLost = false

    /** The addresses that were asked in this try. Some playlists lead back to themselves. */
    private val asked = HashSet<String>()

    /** When all that has come will have been heard, in microseconds. */
    private var lastsUntil = 0L

    // The connection of this try
    private var gauge = Gauge()
    private var declared: Int? = null
    private var heardSince: Long? = null

    fun run() {
        while (true) {
            val began = link.now
            gauge = Gauge()
            declared = null
            heardSince = null
            asked.clear()
            val problem = attempt()
            // A file is heard as often as it comes. Of a station most of what comes at first is known.
            link.unlessStopped { if (problem is FileOver) output.startOver() else lastsUntil = 0 }
            Log.w(TAG, "${Address.hostOf(url)}: ${problem.message ?: problem}")

            val pause = patience.pause(began, heardSince, link.now, networks().isNotEmpty())
            if (pause == null || patience.isFirst && isFinal(problem)) return events.failed()
            if (!patience.isFirst && !isLost) {
                isLost = true
                events.lost()
            }
            rest(pause)
            turn++
        }
    }

    private fun isFinal(problem: IOException) = problem is NoRadio || problem is Refused && problem.isFinal

    private fun attempt(): IOException = try {
        receive(url, 0)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e as? IOException ?: IOException(e)
    } catch (e: VirtualMachineError) {
        // What a server sends may be damaged in ways that nobody thought of. It must not end the app.
        IOException("Too much for the memory: $e")
    }

    /** Waits, but no longer than until there is another network. */
    private fun rest(ms: Long) {
        val until = link.now + ms
        var before = networks()
        while (link.now < until) {
            link.rest(minOf(1000, until - link.now))
            val after = networks()
            if (after.isNotEmpty() && after != before) return patience.freshNetwork(link.now)
            before = after
        }
    }

    // Following the address

    private fun receive(address: String, depth: Int): Nothing {
        if (!asked.add(address) || asked.size > MOST_QUESTIONS) throw NoRadio("Playlists that only lead to others")
        val (base, text) = link.get(address, HEADERS, SILENCE).use { reply ->
            if (reply.status !in 200..299) throw Refused(reply.status, address)
            val interval = reply.headers["icy-metaint"]?.toIntOrNull() ?: 0
            val body = if (interval > 0) IcyBody(reply.body, interval) { Titles.ofBlock(it)?.let(::text) } else reply.body
            val head = body.readUpTo(HEAD, isLimit = false)
            when (Content.of(reply.type, head)) {
                Content.SOUND -> {
                    declared = Rates.of(reply.headers)
                    play(head, body)
                    throw if ("content-length" in reply.headers) FileOver() else EOFException("The station has hung up")
                }
                Content.PLAYLIST -> reply.address to Titles.decode(head + body.readUpTo(LONGEST_LIST - head.size))
                Content.OTHER -> throw NoRadio("No sound that Welle can play, but \"${reply.type}\"")
            }
        }
        if (PlaylistReader.isHls(text)) hls.receive(base, text, turn)

        val entries = PlaylistReader.read(text, base)?.takeIf { it.isNotEmpty() && depth < DEEPEST } ?: throw NoRadio("Neither sound nor a playlist")
        var problem: IOException? = null
        for (entry in inOrder(entries).take(MOST_ENTRIES)) {
            try {
                receive(entry.url, depth + 1)
            } catch (e: IOException) {
                if (heardSince != null) throw e
                // If one of them may answer later, that is what counts.
                if (problem == null || isFinal(problem)) problem = e
            }
        }
        throw problem!!
    }

    /** The entries of a playlist are either the same on several servers, or several qualities. */
    private fun inOrder(entries: List<PlaylistReader.Entry>): List<PlaylistReader.Entry> {
        val rates = entries.map { Rates.of(it.name) ?: Rates.of(it.url.substringBefore('?').substringAfter("://").substringAfter('/')) }
        val known = rates.filterNotNull()
        val fitting = if (known.size < entries.size) entries else {
            val rate = Rates.choose(known, quality)
            entries.filterIndexed { i, _ -> rates[i] == rate }
        }
        val first = turn % fitting.size
        return fitting.drop(first) + fitting.take(first) + (entries - fitting.toSet())
    }

    // Playing what comes

    private fun play(head: ByteArray, body: InputStream) {
        unwrapper.reset()
        unwrapper.begin()
        take(head, head.size)
        val data = ByteArray(8192)
        while (true) {
            val n = body.read(data)
            if (n < 0) return
            take(data, n)
        }
    }

    private fun take(data: ByteArray, count: Int) {
        unwrapper.add(data, count)
        if (unwrapper.isHopeless) throw NoRadio("No sound that Welle can play")
        // Behind some addresses is a file, which comes faster than it sounds.
        while (lastsUntil / 1000 - link.now > FAR_AHEAD) link.rest(1000)
    }

    private fun frame(info: FrameHeader.Info, data: ByteArray) {
        link.unlessStopped { output.frame(info.format, data) }
        lastsUntil = maxOf(lastsUntil, link.now * 1000) + info.format.frameUs
        gauge.add(info, link.now)
        if (heardSince == null) {
            val stream = gauge.info(link.now, declared, unwrapper.isPlus || hls.isPlus) ?: return
            heardSince = link.now
            isLost = false
            events.connected(stream)
        }
    }

    private fun text(text: RadioText) = link.unlessStopped { output.text(text) }

    private companion object {
        const val TAG = "Welle"
        val HEADERS = mapOf("Icy-MetaData" to "1", "Accept-Encoding" to "identity")
        const val SILENCE = 12_000
        const val HEAD = 1024
        const val LONGEST_LIST = 4_000_000
        const val MOST_ENTRIES = 5
        const val DEEPEST = 5
        const val MOST_QUESTIONS = 25
        const val FAR_AHEAD = 60_000
    }
}

/** Everything up to the end, or at most [limit] bytes. More than that is an error if it [isLimit]. */
internal fun InputStream.readUpTo(limit: Int, isLimit: Boolean = true): ByteArray {
    val out = ByteArrayOutputStream()
    val data = ByteArray(minOf(limit, 8192))
    while (out.size() < limit) {
        val n = read(data, 0, minOf(data.size, limit - out.size()))
        if (n < 0) return out.toByteArray()
        out.write(data, 0, n)
    }
    if (isLimit) throw IOException("More than $limit bytes")
    return out.toByteArray()
}
