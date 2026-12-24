package me.ri3d.welle.net

import android.util.Log
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Station
import me.ri3d.welle.data.parseJson
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.text.Normalizer
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

/**
 * Finds web stations with the Radio Browser project, whose server the listener can choose, and in playlists.
 *
 * [stream] makes a web stream of its own to try stations with, apart from the one that plays. What it loads goes to
 * [loaded], in bytes.
 */
class RadioBrowser(
    private val http: Http,
    private val names: Names,
    private val prefs: Prefs,
    private val loop: Loop,
    private val stream: () -> WebStream,
    private val loaded: (Long) -> Unit = {},
    private val work: Executor = workers("Search"),
) : WebSearch {
    private var question: Question<*>? = null

    override fun find(name: String, country: String, genre: String, done: (List<WebHit>?) -> Unit) {
        val typed = prefs.searchService.trim().trimEnd('/')
        val server = if ("://" in typed) typed else "https://$typed"
        val words = "/json/stations/search?" + listOf(
            "name" to name.trim(),
            "countrycode" to country.trim(),
            "tag" to genre.trim(),
            "hidebroken" to "true",
            "order" to "clickcount",
            "reverse" to "true",
            "limit" to "$MOST_HITS",
        ).filter { it.second.isNotEmpty() }.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8").replace("+", "%20")}" }
        begin(Errand(done) { hits(String(read(it.connect((if (it.isSecondTry) otherThan(server) else server) + words).body, MOST_BYTES))) })
    }

    /** Volunteers run the servers of the project, and all of them know the same stations. So if one is down, another may help. */
    private fun otherThan(server: String): String {
        val host = Address.of(server)?.host ?: return server
        if (!host.endsWith(PROJECT)) return server
        return try {
            names.hosts("_api._tcp.$PROJECT").find { !it.name.equals(host, ignoreCase = true) }?.let { "https://${it.name}:${it.port}" }
        } catch (e: IOException) {
            null
        } ?: server
    }

    override fun open(address: String, done: (Playlist?) -> Unit) {
        val tidy = Address.of(address)?.toString() ?: address
        begin(Errand(done) { playlist(it.connect(tidy), tidy) })
    }

    override fun open(file: PickedFile, done: (Playlist?) -> Unit) = begin(
        Errand(done) { stations(file.open().use(::text), "")?.let { Playlist(file.name, it) } },
    )

    override fun test(station: Station, done: (StreamInfo?) -> Unit) = begin(Trial(station, done))

    override fun cancel() {
        val old = question ?: return
        question = null
        old.end()
    }

    private fun begin(next: Question<*>) {
        cancel()
        question = next
        next.start()
    }

    /** The server has answered, but not with what was asked for. */
    private class Refusal(message: String) : IOException(message)

    /** Something the listener wants to know. When another question comes first it ends without an answer. */
    private abstract inner class Question<T>(private val done: (T?) -> Unit, private val patienceMs: Long) {
        private var forget = {}

        open fun start() {
            forget = loop.later(patienceMs) { answer(null) }
        }

        fun answer(result: T?) {
            if (question !== this) return
            cancel()
            done(result)
        }

        /** Lets go of everything. Called once. */
        open fun end() = forget()
    }

    /** A question that is answered by loading something. [find] works in the background. */
    private inner class Errand<T>(done: (T?) -> Unit, private val find: (Errand<T>) -> T?) : Question<T>(done, LOAD_MS) {
        private var isOver = false
        private var reply: Http.Reply? = null

        var isSecondTry = false
            private set

        override fun start() {
            super.start()
            work.execute {
                val result = try {
                    findTwice()
                } catch (e: IOException) {
                    Log.w("Welle", "Search: $e")
                    null
                } catch (e: JSONException) {
                    Log.w("Welle", "No answer of a search service: ${e.message?.take(100)}")
                    null
                } catch (e: RuntimeException) {
                    // A file from another app can fail in any way, for example when Welle may not read it after all.
                    Log.w("Welle", "Cannot read: $e")
                    null
                }
                loop.post { answer(result) }
            }
        }

        /** Any connection can break, so there is a second try. */
        private fun findTwice(): T? = try {
            find(this)
        } catch (e: Refusal) {
            throw e
        } catch (e: IOException) {
            close()
            if (synchronized(this) { isOver }) throw e
            Log.w("Welle", "Search, once more: $e")
            isSecondTry = true
            find(this)
        }

        /** The connection stays open as long as the question. */
        fun connect(address: String): Http.Reply {
            val new = http.get(address)
            val isLate = synchronized(this) {
                reply = new
                isOver
            }
            if (isLate) close()
            if (new.status in 200..299) return new
            val message = "${new.status} from ${Address.hostOf(address)}"
            throw if (new.status >= 500) IOException(message) else Refusal(message)
        }

        override fun end() {
            super.end()
            synchronized(this) { isOver = true }
            // Even closing may have to wait for the network.
            work.execute(::close)
        }

        private fun close() {
            try {
                synchronized(this) { reply.also { reply = null } }?.close()
            } catch (e: IOException) {
                // It is closed enough.
            }
        }
    }

    /** Plays a station into nowhere until there is no doubt that it sends sound. */
    private inner class Trial(private val station: Station, done: (StreamInfo?) -> Unit) :
        Question<StreamInfo>(done, TRIAL_MS), WebStream.Listener, Sink {
        private val web = stream()
        private val frames = AtomicInteger()
        private var info: StreamInfo? = null

        override fun start() {
            super.start()
            web.open(station.url, prefs.quality, this, this)
        }

        override fun end() {
            super.end()
            web.close()
        }

        private fun judge() {
            if (info != null && frames.get() >= ENOUGH_FRAMES) answer(info)
        }

        override fun connected(info: StreamInfo) {
            this.info = info
            judge()
        }

        override fun failed() = answer(null)
        override fun lost() = Unit
        override fun loaded(bytes: Long) = this@RadioBrowser.loaded(bytes)

        override fun frame(data: ByteArray) {
            if (frames.incrementAndGet() == ENOUGH_FRAMES) loop.post(::judge)
        }

        override fun format(format: Format) = Unit
        override fun text(text: RadioText) = Unit
        override fun slide(slide: Slide) = Unit
    }

    internal companion object {
        private const val PROJECT = "radio-browser.info"
        private const val MOST_HITS = 60
        private const val MOST_BYTES = 1_000_000
        private const val LOAD_MS = 20_000L
        private const val TRIAL_MS = 10_000L
        private const val ENOUGH_FRAMES = 10

        /** So many bytes tell a text from a stream. */
        private const val START = 512

        /** The longest name that is believed, in letters. */
        private const val LONG = 60

        /** What the service calls the formats that Welle can play. Two with a comma between them are a video. */
        private val PLAYABLE = setOf("MP3", "AAC", "AAC+", "UNKNOWN", "")

        /** Reads the answer of the search service. Each station comes once, although many are listed several times. */
        fun hits(json: String): List<WebHit> {
            val list = parseJson("{\"all\":$json}")?.optJSONArray("all") ?: throw JSONException("No list")
            val seen = HashSet<String>()
            val hits = ArrayList<WebHit>()
            for (i in 0 until list.length()) {
                val station = list.optJSONObject(i) ?: continue
                if (station.text("codec").uppercase() !in PLAYABLE) continue
                val address = Address.of(station.text("url_resolved")) ?: Address.of(station.text("url")) ?: continue
                val name = tidy(station.text("name")).ifEmpty { address.host }
                val marks = listOf(address.toString().substringAfter("://"), Station.plain(name) + " " + address.host)
                if (marks.any { it in seen }) continue
                seen += marks
                hits += WebHit(name, address.toString(), Address.of(station.text("favicon"))?.toString().orEmpty())
            }
            return hits
        }

        private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim()

        /** What lies at an address that the listener typed: a playlist, or a stream, which is like a playlist with one station. */
        private fun playlist(reply: Http.Reply, address: String): Playlist? {
            val body = BufferedInputStream(reply.body, 8192)
            body.mark(START)
            val start = read(body, START)
            body.reset()
            if (start.isEmpty()) return null
            val isText = start.none { it in 0..8 || it in 14..31 }
            val text = if (isText) text(body) else ""
            val isStream = if (isText) PlaylistReader.isHls(text) else isSound(reply.type, address, start)
            val stations = if (isStream) {
                // What was typed, not where it led to: a station may have another server tomorrow.
                listOf(WebHit(tidy(reply.headers["icy-name"].orEmpty()).ifEmpty { hostOf(address) }, address))
            } else {
                stations(text, reply.address)
            }
            return stations?.let { Playlist(fileName(address), it) }
        }

        private fun isSound(type: String, address: String, start: ByteArray): Boolean =
            type.startsWith("audio/") && StreamLink.kindOf(type, address) != null ||
                // Some servers do not say what they send. MPEG and AAC frames start with eleven ones, or tags come first.
                (type.isEmpty() || type == "application/octet-stream") && start.size > 2 &&
                (start[0].toInt() == -1 && start[1].toInt() and 0xE0 == 0xE0 || String(start, 0, 3, Charsets.ISO_8859_1) == "ID3")

        /** The stations of a playlist, or null if it is none or has none. */
        private fun stations(text: String, base: String): List<WebHit>? =
            PlaylistReader.read(text, base)?.map { WebHit(tidy(it.name).ifEmpty { hostOf(it.url) }, it.url) }
                ?.distinctBy { it.url }?.takeIf { it.isNotEmpty() }

        private fun hostOf(address: String) = Address.of(address)?.host ?: address

        /** "my-stations.m3u" */
        private fun fileName(address: String): String {
            val name = address.substringBefore('?').substringBefore('#').substringAfter("://").trimEnd('/').substringAfterLast('/')
            return try {
                tidy(URLDecoder.decode(name.replace("+", "%2B"), "UTF-8"))
            } catch (e: IllegalArgumentException) {
                name
            }
        }

        /** Playlists do not say how they are written. What is no UTF-8 was made on an old Windows. */
        fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }

        /** A text, or as many whole lines of it as Welle reads. */
        private fun text(input: InputStream): String {
            val bytes = read(input, MOST_BYTES)
            return decode(bytes).let { if (bytes.size < MOST_BYTES) it else it.substringBeforeLast('\n') }
        }

        /** All there is, but at most [most] bytes. */
        private fun read(input: InputStream, most: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val part = ByteArray(8192)
            while (out.size() < most) {
                val n = input.read(part, 0, minOf(part.size, most - out.size()))
                if (n < 0) break
                out.write(part, 0, n)
            }
            return out.toByteArray()
        }

        /** Names come with line breaks, invisible marks and little pictures that old Android cannot draw. */
        fun tidy(name: String): String {
            // Mathematical letters, which some use as a fancy font, become plain ones.
            val plain = Normalizer.normalize(name, if (name.any { it.isSurrogate() }) Normalizer.Form.NFKC else Normalizer.Form.NFC)
            val text = StringBuilder()
            for (c in plain) when (Character.getType(c).toByte()) {
                Character.CONTROL, Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> text.append(' ')
                Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> Unit
                else -> if (c !in VARIATIONS) text.append(c)
            }
            return shorten(text.split(' ').filter { it.isNotEmpty() }.joinToString(" "))
        }

        /** Some write all the words they want to be found with behind their name. */
        private fun shorten(name: String): String {
            if (name.length <= LONG) return name
            val end = listOf(" || ", " | ", " - ", ", ").map { name.indexOf(it) }.find { it in 6..LONG } ?: name.lastIndexOf(' ', LONG)
            return name.substring(0, if (end > 0) end else LONG)
        }

        /** They choose how the character before them looks. */
        private val VARIATIONS = '\uFE00'..'\uFE0F'
    }
}
