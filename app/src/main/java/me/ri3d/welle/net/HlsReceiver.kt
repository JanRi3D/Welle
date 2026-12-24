package me.ri3d.welle.net

import android.util.Log
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.HlsPlaylist.Key
import me.ri3d.welle.net.HlsPlaylist.Part
import me.ri3d.welle.net.HlsPlaylist.Segment
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * Receives a station by HTTP Live Streaming, one file after the other as its playlist lists them. It
 * remembers where it was, so that after an interruption everything goes on in the middle of a file.
 */
internal class HlsReceiver(
    private val link: Link,
    private val quality: Quality,
    private val unwrapper: Unwrapper,
    /** Takes what was loaded, and knows when it is too much. */
    private val take: (ByteArray, Int) -> Unit,
    private val song: (RadioText) -> Unit,
) {
    /** The playlist says that the sound is AAC+. */
    var isPlus = false
        private set

    /** The last segment that is done, and the one after it if some of it is there. */
    private var last: Segment? = null
    private var begun: Progress? = null

    private var start: Part? = null
    private var key: Pair<String, ByteArray>? = null
    private var maySkip = true

    private val data = ByteArray(16_384)
    private var heardAt = 0L
    private var misses = 0

    private class Progress(val segment: Segment, val unlocker: Unlocker?) {
        var done = 0L
    }

    /** Goes on until something is wrong. The playlist [text] was found at an address. */
    fun receive(address: String, text: String, turn: Int): Nothing {
        misses = 0
        var url = address
        var list = HlsPlaylist.read(text, address)
        repeat(3) {
            val variants = list.inOrder(quality, turn).ifEmpty { return@repeat }
            val (from, inside) = patiently { load(variants) }
            url = from
            list = HlsPlaylist.read(inside, from)
        }
        if (list.variants.isNotEmpty()) throw NoRadio("Playlists that only lead to others")

        var isSameList = false
        var loadedAt = link.now
        var grownAt = loadedAt
        while (true) {
            val waiting = waiting(list, isSameList)
            waiting.forEach(::play)
            if (list.ended) throw EOFException("The programme is over")
            if (waiting.isNotEmpty()) grownAt = link.now
            if (link.now - grownAt > maxOf(ENOUGH, 2 * list.targetMs + 3000)) throw IOException("The playlist does not go on")

            val pause = if (waiting.isNotEmpty()) loadedAt + minOf(list.segments.last().ms, list.targetMs) - link.now else list.targetMs / 2
            if (pause > 0) link.rest(pause)
            loadedAt = link.now
            val (from, inside) = patiently { reload(url, list) }
            if (!from.endsWith(SKIP)) url = from
            list = HlsPlaylist.read(inside, from)
            isSameList = true
        }
    }

    /** Loads the playlist of the first variant that is there. Some stations offer more than they have. */
    private fun load(variants: List<HlsPlaylist.Variant>): Pair<String, String> {
        var refusal: Refused? = null
        for (variant in variants.take(MOST_VARIANTS)) {
            isPlus = "mp4a.40.5" in variant.codecs || "mp4a.40.29" in variant.codecs
            try {
                return load(variant.url)
            } catch (e: Refused) {
                // If one of them may answer later, that is what counts.
                if (refusal == null || !refusal.isTemporary) refusal = e
            }
        }
        throw refusal!!
    }

    /** Asks for a playlist again, without what is old if the server offers that. */
    private fun reload(url: String, list: HlsPlaylist): Pair<String, String> {
        if (list.canSkip && maySkip) {
            try {
                return load(url + (if ('?' in url) "&" else "?") + SKIP)
            } catch (e: Refused) {
                if (e.isTemporary) throw e
                maySkip = false
            }
        }
        return load(url)
    }

    // Which segments come next

    private fun waiting(list: HlsPlaylist, isSameList: Boolean): List<Segment> {
        val all = list.segments
        val last = last
        if (all.isEmpty()) return all
        if (last == null) return if (list.ended) all else newest(all)
        // Another server may count the same way, but have other files.
        val isOther = !isSameList && all.any { it.number == last.number && !it.isSameAs(last) }
        val hasRestarted = all.last().number < last.number - all.size
        if (isOther || hasRestarted) return newest(all)

        val fresh = all.filter { it.number > last.number }
        val isTooLate = fresh.size == all.size && fresh[0].number > last.number + 1
        return if (!list.ended && (isTooLate || fresh.sumOf { it.ms } > FAR_BEHIND)) newest(fresh) else fresh
    }

    /** Some way before the end, because that is what remains when the network is gone for a while. */
    private fun newest(segments: List<Segment>): List<Segment> {
        var ms = 0L
        val count = segments.asReversed().withIndex().indexOfFirst { (i, segment) ->
            ms += segment.ms
            i >= 2 && ms >= RESERVE
        }
        return if (count < 0) segments else segments.takeLast(count + 1)
    }

    // Loading a segment

    private fun play(segment: Segment) {
        val before = last
        val progress = begun?.takeIf { it.segment.isSameAs(segment) } ?: begin(segment, isNext = before != null && before.number + 1 == segment.number)
        begun = progress
        try {
            try {
                patiently { load(progress, segment) }
            } catch (e: Refused) {
                if (!e.isGone) throw e
                // The playlist may be a little faster than the files.
                link.rest(2000)
                patiently { load(progress, segment) }
            }
            progress.unlocker?.end()?.let { take(it, it.size) }
            misses = 0
        } catch (e: Refused) {
            // One file may be missing, but not all of them.
            if (!e.isGone || ++misses == 3) throw IOException(e.message)
            Log.w(TAG, "HLS: ${e.message}")
        }
        unwrapper.end()
        last = segment
        begun = null
    }

    private fun begin(segment: Segment, isNext: Boolean): Progress {
        if (segment.isCut || !isNext) unwrapper.reset()
        val start = segment.start
        if (start != null && start != this.start) {
            val progress = Progress(segment, unlocker(segment.startKey, segment))
            unwrapper.begin()
            patiently { load(progress, segment, start) }
            progress.unlocker?.end()?.let { take(it, it.size) }
            unwrapper.end()
        }
        this.start = start
        Titles.read(segment.title)?.takeIf { it.isSong }?.let(song)
        val progress = Progress(segment, unlocker(segment.key, segment))
        unwrapper.begin(segment.file.from)
        return progress
    }

    private fun unlocker(key: Key?, segment: Segment): Unlocker? {
        if (key == null) return null
        if (key.url.isEmpty()) throw NoRadio("The station is encrypted")
        val bytes = this.key?.takeIf { it.first == key.url }?.second ?: patiently { loadKey(key.url) }
        this.key = key.url to bytes
        return Unlocker(bytes, key.startOf(segment))
    }

    private fun loadKey(url: String): ByteArray = ask(url).use { reply ->
        if (reply.status !in 200..299) throw Refused(reply.status, url)
        reply.body.readUpTo(KEY + 1, isLimit = false).also { if (it.size != KEY) throw NoRadio("The station is encrypted") }
    }

    /** Loads what is still missing of a part. */
    private fun load(progress: Progress, segment: Segment, part: Part = segment.file) {
        val from = part.from + progress.done
        val left = if (part.length < 0) Long.MAX_VALUE else part.length - progress.done
        if (left == 0L) return
        val range = if (part.length < 0) "bytes=$from-" else "bytes=$from-${from + left - 1}"
        ask(part.url, if (from > 0 || part.length >= 0) mapOf("Range" to range) else emptyMap()).use { reply ->
            if (reply.status == 416 && progress.done > 0) return // Nothing was missing.
            if (reply.status !in 200..299) throw Refused(reply.status, part.url)
            if (reply.status != 206) skip(reply.body, from) // It sends all of it, although it was not asked to.
            var missing = left
            while (missing > 0) {
                val n = reply.body.read(data, 0, minOf(data.size.toLong(), missing).toInt())
                if (n < 0) return
                heardAt = link.now
                missing -= n
                progress.done += n
                val plain = progress.unlocker?.open(data, n)
                if (plain == null) take(data, n) else take(plain, plain.size)
            }
        }
    }

    private fun skip(body: InputStream, count: Long) {
        var left = count
        while (left > 0) {
            val n = body.read(data, 0, minOf(data.size.toLong(), left).toInt())
            if (n < 0) throw EOFException("The file has become shorter")
            left -= n
        }
    }

    // Asking

    /** A playlist, and where it really was. */
    private fun load(url: String): Pair<String, String> =
        ask(url, mapOf("Accept-Encoding" to "gzip")).use { reply ->
            if (reply.status !in 200..299) throw Refused(reply.status, url)
            val text = Titles.decode(reply.body.readUpTo(LONGEST_LIST))
            if (!text.trimStart('\uFEFF').startsWith("#EXTM3U")) throw IOException("No playlist from ${Address.hostOf(url)}")
            reply.address to text
        }

    private fun ask(url: String, headers: Map<String, String> = emptyMap()) = link.get(url, headers, TIMEOUT)

    /** Tries again when the network fails, but not for longer than a silent station is waited for. */
    private inline fun <T> patiently(action: () -> T): T {
        heardAt = link.now
        while (true) {
            try {
                return action()
            } catch (e: Refused) {
                if (!e.isTemporary || link.now - heardAt > ENOUGH) throw e
            } catch (e: NoRadio) {
                throw e
            } catch (e: IOException) {
                if (link.now - heardAt > ENOUGH) throw e
            }
            link.rest(1000)
        }
    }

    private companion object {
        const val TAG = "Welle"
        const val RESERVE = 20_000L
        const val FAR_BEHIND = 60_000L

        /** Less than [ENOUGH], so that a question that got lost can be asked again. */
        const val TIMEOUT = 6000
        const val ENOUGH = 12_000L
        const val LONGEST_LIST = 4_000_000

        /** The bytes of a key. */
        const val KEY = 16
        const val MOST_VARIANTS = 6
        const val SKIP = "_HLS_skip=YES"
    }
}
