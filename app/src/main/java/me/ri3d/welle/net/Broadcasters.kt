package me.ri3d.welle.net

import android.util.Log
import me.ri3d.welle.data.Station
import org.json.JSONException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/**
 * What broadcasters publish about their DAB stations. Each station has a name under radiodns.org, which leads to a
 * document of its broadcaster (ETSI TS 103 270 and TS 102 818).
 *
 * The answers stay in [folder], so that a document is loaded once a week for all the stations in it. All calls block;
 * any thread may call.
 */
internal class Broadcasters(
    private val http: Http,
    private val names: Names,
    private val folder: File,
    private val now: () -> Long,
    private val parser: () -> XmlPullParser,
) {
    /** What is known about a station. [info] is null when its broadcaster publishes nothing. */
    class Known(val info: ServiceInfo?, val isRecent: Boolean)

    /** Where a name leads to. [address] is null when it leads nowhere. */
    private class Pointer(val at: Long, val address: String?)

    private class Load(val start: Long, val task: FutureTask<Boolean>)

    /** A file could not be read and is gone, so that the document will be loaded again. */
    private class Damaged : IOException("Damaged")

    /**
     * Something else came, such as the page on which a Wi-Fi wants its guests to log in. That does not tell what the
     * broadcaster has.
     */
    private class OtherPage : IOException("No station document")

    private val loads = HashMap<File, Load>()
    private val index = File(folder, "names")
    private val pointers by lazy(::readPointers)

    /** What was found out before, without using the network. Null when nobody asked about the station yet. */
    fun recall(station: Station): Known? {
        var recent = true
        for (name in namesOf(station)) {
            val pointer = pointerOf(name) ?: return null
            recent = recent && isRecent(pointer)
            val file = fileOf(pointer.address ?: continue)
            recent = recent && isRecent(file)
            try {
                find(station, file)?.let { return Known(it, recent) }
            } catch (e: IOException) {
                return null
            }
        }
        return Known(null, recent)
    }

    /** Asks the broadcaster, unless the answer is known and not too old. Null when it publishes nothing about the station. */
    @Throws(IOException::class)
    fun ask(station: Station): ServiceInfo? {
        var trouble: IOException? = null
        for (name in namesOf(station)) {
            try {
                val file = documentOf(name) ?: continue
                val info = try {
                    find(station, file)
                } catch (e: Damaged) {
                    find(station, documentOf(name) ?: continue)
                }
                info?.let { return it }
            } catch (e: Names.Silence) {
                throw e
            } catch (e: IOException) {
                trouble = e
            }
        }
        trouble?.let { throw it }
        return null
    }

    /** The document that a name leads to, or null if it leads nowhere. */
    private fun documentOf(name: String): File? {
        val old = pointerOf(name)
        if (old != null && isRecent(old)) return old.address?.let(::load)
        try {
            val address = names.alias(name)?.let(::publishedAt)
            remember(name, address)
            return address?.let(::fileOf)
        } catch (e: IOException) {
            return old?.address?.let(::fileOf)?.takeIf { it.isFile } ?: throw e
        }
    }

    /** The address of the document of a broadcaster, or null if it has none. */
    private fun publishedAt(broadcaster: String): String? {
        var trouble: IOException? = null
        for (service in SERVICES) for (host in names.hosts("${service.name}._tcp.$broadcaster")) {
            val port = if (host.port == service.port) "" else ":${host.port}"
            for (path in PATHS) {
                val address = "${service.scheme}://${host.name}$port$path"
                try {
                    if (load(address) != null) return address
                } catch (e: IOException) {
                    trouble = e
                    // If this host does not answer, the next one may still be there.
                    if (e !is OtherPage) break
                }
            }
        }
        trouble?.let { throw it }
        return null
    }

    /**
     * The document at an address, or null if there is none. Those who want the same one at about the same time share the
     * download, and its failure, too.
     */
    private fun load(address: String): File? {
        val file = fileOf(address)
        val start = System.nanoTime()
        val load = synchronized(loads) {
            loads[file]?.takeIf { !it.task.isDone || start - it.start < SHARED_NS }
                ?: Load(start, FutureTask { isRecent(file) || fetchTwice(address, file) }).also { loads[file] = it }
        }
        // Only the first one really runs it, the others wait below.
        load.task.run()
        try {
            return if (load.task.get()) file else null
        } catch (e: ExecutionException) {
            Log.w("Welle", "No station document from $address: ${e.cause}")
            // An old one is better than none.
            if (file.isFile) return file
            throw e.cause as? OtherPage ?: IOException("$address: ${e.cause}")
        }
    }

    /** Any connection can break, so what fails quickly gets a second chance. */
    private fun fetchTwice(address: String, file: File): Boolean {
        val start = System.nanoTime()
        return try {
            fetch(address, file)
        } catch (e: IOException) {
            if (e is OtherPage || System.nanoTime() - start > QUICK_NS) throw e
            fetch(address, file)
        }
    }

    /** Writes the stations of a document into a file, one in a line. False if there is no such document, or no station in it. */
    private fun fetch(address: String, file: File): Boolean {
        folder.mkdirs()
        val draft = File(file.path + ".new")
        var count = 0
        var isWhole = true
        var isDocument = false
        try {
            http.get(address).use { reply ->
                when (reply.status) {
                    in 200..299 -> Unit
                    408, 429, in 500..599 -> throw IOException("${reply.status}")
                    else -> return false
                }
                val document = Bounded(reply.body, MOST_BYTES, LOAD_MS)
                draft.outputStream().use { raw ->
                    val out = raw.bufferedWriter()
                    val reader = ServiceReader(parser(), reply.address)
                    try {
                        reader.read(document) {
                            out.write(it.write())
                            out.newLine()
                            count++
                        }
                    } catch (e: XmlPullParserException) {
                        isWhole = false
                    } catch (e: RuntimeException) {
                        // Old parsers stumble over some mistakes in this way.
                        isWhole = false
                    }
                    isDocument = reader.isDocument
                    out.flush()
                    // A car can take the power away at any moment, and then the file would be empty.
                    raw.fd.sync()
                }
            }
            if (count == 0) return if (isDocument) false else throw OtherPage()
            if (!file.replaceBy(draft)) throw IOException("Cannot write $file")
            // What was before a mistake is good for now, but the mistake may soon be corrected.
            file.setLastModified(if (isWhole) now() else maxOf(0, now() - WEEK + DAY))
            return true
        } finally {
            draft.delete()
        }
    }

    /** What a document that was loaded before tells about a station. */
    @Throws(Damaged::class, IOException::class)
    private fun find(station: Station, file: File): ServiceInfo? {
        val sid = ".%04x.".format(station.sid)
        var best: ServiceInfo? = null
        try {
            file.forEachLine { line ->
                if (sid in line) {
                    val info = ServiceInfo.read(line)
                    if (info.match(station) > (best?.match(station) ?: 0)) best = info
                }
            }
        } catch (e: JSONException) {
            file.delete()
            synchronized(loads) { loads.remove(file) }
            throw Damaged()
        }
        return best
    }

    private fun fileOf(address: String) = File(folder, URLEncoder.encode(address, "UTF-8").takeLast(200))

    // What is known about names

    private fun pointerOf(name: String): Pointer? = synchronized(pointers) { pointers[name] }

    private fun remember(name: String, address: String?) = synchronized(pointers) {
        pointers[name] = Pointer(now(), address)
        try {
            folder.mkdirs()
            val draft = File(index.path + ".new")
            draft.writeText(pointers.entries.joinToString("\n") { "${it.key} ${it.value.at} ${it.value.address ?: "-"}" })
            index.replaceBy(draft)
        } catch (e: IOException) {
            Log.w("Welle", "Cannot remember where $name leads to: $e")
        }
        Unit
    }

    private fun readPointers(): HashMap<String, Pointer> {
        val found = HashMap<String, Pointer>()
        try {
            if (index.isFile) index.forEachLine { line ->
                val parts = line.split(' ')
                val at = parts.getOrNull(1)?.toLongOrNull()
                if (parts.size == 3 && at != null && isRecent(at, KEPT)) found[parts[0]] = Pointer(at, parts[2].takeIf { it != "-" })
            }
        } catch (e: IOException) {
            Log.w("Welle", "Cannot read $index: $e")
        }
        folder.listFiles()?.filter { it != index && !isRecent(it.lastModified(), KEPT) }?.forEach { it.delete() }
        return found
    }

    private fun isRecent(pointer: Pointer) = isRecent(pointer.at, if (pointer.address == null) DAY else WEEK)

    private fun isRecent(file: File) = file.length() > 0 && isRecent(file.lastModified(), WEEK)

    private fun isRecent(at: Long, keep: Long): Boolean {
        val time = now()
        // Before the clock is set nobody can tell how old something is.
        return !canBeNow(time) || time - at in -DAY..keep
    }

    private class Service(val name: String, val scheme: String, val port: Int)

    companion object {
        /** The plain one first: it also works while the clock of the car radio is wrong and no certificate seems valid. */
        private val SERVICES = listOf(Service("_radioepg", "http", 80), Service("_radiospi", "https", 443))
        private val PATHS = listOf("/radiodns/spi/3.1/SI.xml", "/radiodns/epg/XSI.xml")

        /** The countries of Europe share five codes. They are tried when the ensemble does not send its own. */
        private val EUROPE = 0xE0..0xE4

        private const val LOAD_MS = 180_000L
        private const val MOST_BYTES = 50_000_000L
        private const val SHARED_NS = 30_000_000_000
        private const val QUICK_NS = 5_000_000_000
        private const val DAY = 86_400_000L
        private const val WEEK = 7 * DAY
        private const val KEPT = 60 * DAY

        /** The names under which a station can be registered: one for each ensemble that carries it. */
        fun namesOf(station: Station): List<String> {
            val sid = "%04x".format(station.sid)
            val names = ArrayList<String>()
            for (ecc in if (station.ecc != 0) listOf(station.ecc) else EUROPE) for (spot in station.spots) for (scids in listOf(station.scids, 0)) {
                names += "%x.%s.%04x.%s%02x.dab.radiodns.org".format(scids, sid, spot.ensembleId, sid[0], ecc)
            }
            return names.distinct()
        }
    }
}
