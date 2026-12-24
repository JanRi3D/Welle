package me.ri3d.welle.logo

import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.LogoNote
import me.ri3d.welle.data.Logos
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Station
import me.ri3d.welle.data.Storage
import me.ri3d.welle.logo.LogoFolder.Origin
import me.ri3d.welle.net.Http
import me.ri3d.welle.net.Names
import me.ri3d.welle.net.RadioDns
import me.ri3d.welle.net.canBeNow
import me.ri3d.welle.net.workers
import java.io.File
import java.io.IOException
import java.util.Queue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingDeque

/** Keeps the logos in a folder, and those that were on the screen last also in memory. */
class LogoStore internal constructor(
    folder: File,
    private val library: Library,
    private val source: LogoSource,
    private val storage: Storage,
    private val loop: Loop,
    private val maker: LogoMaker = BitmapMaker,
    private val now: () -> Long = System::currentTimeMillis,
    /** Reads files for the screen, one after the other, and what was wished for last first. */
    private val shelf: Executor = workers("Logo shelf", 1),
    /** Makes and writes files, one after the other: that needs memory, and the last one wins. */
    private val desk: Executor = workers("Logo desk", 1),
    /** Waits for the network and for slow sticks. */
    private val outside: Executor = workers("Logos"),
) : Logos {
    constructor(folder: File, library: Library, dns: RadioDns, http: Http, storage: Storage, loop: Loop) :
        this(folder, library, LogoSource(dns, http), storage, loop)

    private val files = LogoFolder(folder)
    private val inMemory = object : LruCache<String, Bitmap>(maxOf(MEMORY, (Runtime.getRuntime().maxMemory() / 32).toInt())) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** What the files are, by their keys. A station without one is missing here, and all are until the folder was read. */
    private val origins = HashMap<String, Origin>()

    /** The ticket of the one who is reading the folder, or null when that is done. */
    private var listing: Any? = null
    private val isListed get() = listing == null

    /** The stations whose logo is being read, each with a ticket. Who has lost the ticket comes too late. */
    private val reading = HashMap<String, Any>()

    /** The same for the [shelf]. When a long list comes to rest, what the screen shows now is at the end. */
    private val wishes = LinkedBlockingDeque<Pair<String, Any>>()

    /** Changes for a station whenever the listener decides something about its logo. Work that began before is void then. */
    private val decisions = ConcurrentHashMap<String, Any>()

    /** A logo to be fetched, and what was decided about it when that began. */
    private class Errand(val station: Station, val decision: Any?)

    /** What is left of a download that runs. */
    private var errands: Queue<Errand>? = null

    /** Web stations whose icon was looked at since the start, those that wait for it, and how many are being loaded. */
    private val tried = HashSet<String>()
    private val icons = ArrayDeque<Station>()
    private var loadingIcons = 0
    private var hasSettled = false

    override val changes = Changes<String>()
    override val loadChanges = Changes<LogoLoad>()
    override var load = LogoLoad()
        private set(value) {
            field = value
            loadChanges.tell(value)
        }

    init {
        list {}
        library.changes += { lookForIcons() }
        // The radio comes first, and the network needs a moment, too.
        loop.later(SETTLE_MS) {
            hasSettled = true
            lookForIcons()
            sweep()
        }
    }

    // Showing

    override fun get(station: Station): Bitmap? {
        inMemory[station.id]?.let { return it }
        if (has(station.id) || !isListed) read(station.id)
        return null
    }

    override fun has(id: String): Boolean = origins[LogoFolder.key(id)].let { it == Origin.CHOSEN || it == Origin.FOUND }

    private fun read(id: String) {
        val wish = id to (reading[id] ?: Any())
        // Wished for again, it is on the screen now and comes next. One that is no wish any more is being read already.
        if (!wishes.remove(wish) && id in reading) return
        reading[id] = wish.second
        wishes.addLast(wish)
        shelf.execute {
            val (last, ticket) = wishes.pollLast() ?: return@execute
            val picture = files.find(last)?.let(maker::read)
            loop.post {
                if (reading[last] !== ticket) return@post
                reading.remove(last)
                // A damaged file is as good as none.
                if (picture != null) show(last, picture) else origins.remove(LogoFolder.key(last))
            }
        }
    }

    private fun show(id: String, picture: Bitmap?) {
        reading.remove(id)
        if (picture != null) inMemory.put(id, picture) else inMemory.remove(id)
        changes.tell(id)
    }

    private fun list(done: () -> Unit) {
        val ticket = Any()
        listing = ticket
        shelf.execute {
            val found = files.list()
            loop.post {
                if (listing !== ticket) return@post
                listing = null
                for ((key, origin) in found) if (key !in origins) origins[key] = origin
                done()
                lookForIcons()
            }
        }
    }

    /** Forgets what is in memory and reads the folder again, for when its files were replaced from outside, as by a backup. */
    fun reload() {
        stopDownload()
        for (station in library.stations) decide(station.id)
        reading.clear()
        origins.clear()
        inMemory.evictAll()
        list { for (station in library.stations) changes.tell(station.id) }
    }

    // What the listener decides

    override fun set(id: String, picture: PickedFile, done: (Boolean) -> Unit) {
        val decision = decide(id)
        desk.execute {
            val isDone = try {
                maker.make(picture::open, 1)?.let { write(id, it, Origin.CHOSEN, decision) } ?: false
            } catch (e: Exception) {
                Log.w("Welle", "Cannot read a logo: $e")
                false
            }
            loop.post { done(isDone) }
        }
    }

    override fun remove(id: String) {
        val decision = decide(id)
        origins[LogoFolder.key(id)] = Origin.REFUSED
        show(id, null)
        desk.execute {
            try {
                if (decisions[id] === decision) files.refuse(id)
            } catch (e: IOException) {
                Log.w("Welle", "Cannot remove a logo for good: $e")
            }
        }
    }

    private fun decide(id: String): Any = Any().also { decisions[id] = it }

    /** Writes a logo and shows it, unless the listener has decided something else in the meantime. Only on the [desk]. */
    private fun write(id: String, logo: ByteArray, origin: Origin, decision: Any?): Boolean {
        if (decisions[id] !== decision) return false
        try {
            files.write(id, origin, logo)
        } catch (e: IOException) {
            Log.w("Welle", "Cannot save a logo: $e")
            return false
        }
        val picture = files.find(id)?.let(maker::read)
        loop.post {
            if (decisions[id] === decision) {
                origins[LogoFolder.key(id)] = origin
                show(id, picture)
            }
        }
        return true
    }

    /** Remembers an icon that is of no use, so that it is not loaded again at every start. Only on the [desk]. */
    private fun note(errand: Errand) {
        val id = errand.station.id
        if (decisions[id] === errand.decision && files.find(id) == null) files.miss(id, errand.station.icon, now())
    }

    /** Does something on the [desk] and waits for it. */
    private fun <T> atDesk(work: () -> T): T {
        val task = FutureTask(work)
        desk.execute(task)
        return task.get()
    }

    // Downloading

    override fun download() {
        if (errands != null) return
        val stations = library.stations
        load = LogoLoad(stations.isNotEmpty(), total = stations.size, notes = stations.associate { it.id to LogoNote.WAITING })
        if (stations.isEmpty()) return
        val all = ConcurrentLinkedQueue(stations.map { Errand(it, decisions[it.id]) })
        errands = all
        repeat(minOf(DOWNLOADS, stations.size)) { outside.execute { run(all) } }
    }

    override fun stopDownload() {
        val left = errands ?: return
        left.clear()
        errands = null
        load = load.copy(running = false, notes = load.notes.filterValues { it != LogoNote.WAITING })
    }

    /** Several do this at the same time and take the [errands] in turn. */
    private fun run(errands: Queue<Errand>) {
        while (true) {
            val errand = errands.poll() ?: return
            try {
                val isFound = fetch(errand)
                loop.post { if (this.errands === errands) note(errand.station.id, isFound) }
            } catch (e: Names.Silence) {
                // Without a network the others would only be marked as not found.
                loop.post { if (this.errands === errands) stopDownload() }
                return
            }
        }
    }

    private fun note(id: String, isFound: Boolean) {
        val isSet = isFound || has(id)
        val done = load.done + 1
        if (done == load.total) errands = null
        load = load.copy(
            running = errands != null,
            done = done,
            logos = load.logos + if (isSet) 1 else 0,
            notes = load.notes + (id to if (isSet) LogoNote.SET else LogoNote.NOT_FOUND),
        )
    }

    /** Loads a logo from where it is published. False when there is none, or none that is any good. */
    @Throws(Names.Silence::class)
    private fun fetch(errand: Errand): Boolean {
        val id = errand.station.id
        if (files.isChosen(id)) return true
        return try {
            val isFound = source.find(errand.station) { picture ->
                atDesk { maker.make(picture::inputStream, LEAST_PIXELS)?.let { write(id, it, Origin.FOUND, errand.decision) } ?: false }
            }
            if (!isFound && errand.station.icon.isNotEmpty()) atDesk { note(errand) }
            isFound
        } catch (e: Names.Silence) {
            throw e
        } catch (e: Exception) {
            Log.w("Welle", "No logo for ${errand.station.name}: $e")
            false
        }
    }

    /** Web stations bring the address of their icon with them, so it is loaded without being asked for. */
    private fun lookForIcons() {
        if (!isListed || !hasSettled) return
        for (station in library.stations) if (station.isWeb && station.icon.isNotEmpty() && tried.add(station.id)) icons += station
        while (loadingIcons < ICONS) {
            val station = icons.removeFirstOrNull() ?: return
            if (library[station.id] == null || LogoFolder.key(station.id) in origins) continue
            val errand = Errand(station, decisions[station.id])
            loadingIcons++
            outside.execute {
                val isOnline = try {
                    if (!files.isMissing(station.id, station.icon, now())) fetch(errand)
                    true
                } catch (e: Names.Silence) {
                    false
                }
                loop.post {
                    if (isOnline) {
                        goOnWithIcons()
                    } else {
                        icons.addFirst(station)
                        loop.later(OFFLINE_MS, ::goOnWithIcons)
                    }
                }
            }
        }
    }

    private fun goOnWithIcons() {
        loadingIcons--
        lookForIcons()
    }

    /** The logos of stations that are gone may stay for a while, in case they come back with the next scan. */
    private fun sweep() {
        val time = now()
        val keys = library.stations.mapTo(HashSet()) { LogoFolder.key(it.id) }
        if (keys.isNotEmpty() && canBeNow(time)) desk.execute { files.sweep(keys, time) }
    }

    // Packs

    override fun openPack(file: PickedFile, done: (Int?) -> Unit) {
        val stations = library.stations
        outside.execute {
            val set = HashSet<String>()
            val isPack = try {
                val pack = LogoPack(file::open)
                val fitting = pack.match(stations)
                if (!fitting.isNullOrEmpty()) pack.read(fitting.keys) { name, picture ->
                    atDesk {
                        val logo = maker.make(picture::inputStream, 1)
                        if (logo != null) for (station in fitting.getValue(name)) {
                            if (write(station.id, logo, Origin.CHOSEN, decide(station.id))) set += station.id
                        }
                    }
                }
                fitting != null
            } catch (e: Exception) {
                Log.w("Welle", "Cannot read a logo pack to its end: $e")
                // What came before the damage is there and counts.
                set.isNotEmpty()
            }
            loop.post { done(if (isPack) set.size else null) }
        }
    }

    override fun savePack(done: (String?) -> Unit) {
        val stations = library.stations.filter { has(it.id) || !isListed }
        if (stations.isEmpty()) return done(null)
        storage.save(Folder.DOCUMENTS, PACK, "application/zip", { out -> LogoPack.write(out, stations) { files.find(it.id) } }, done)
    }

    private companion object {
        const val PACK = "welle-logos.zip"
        const val MEMORY = 8_000_000

        /** Smaller icons would be a blur on the radio screen; letters look better. */
        const val LEAST_PIXELS = 48
        const val DOWNLOADS = 3
        const val ICONS = 2
        const val SETTLE_MS = 20_000L
        const val OFFLINE_MS = 120_000L
    }
}
