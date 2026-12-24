package me.ri3d.welle.logo

import android.graphics.Bitmap
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.LogoNote
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Station
import me.ri3d.welle.data.Storage
import me.ri3d.welle.net.Names
import me.ri3d.welle.net.PaperDocuments
import me.ri3d.welle.net.PaperLoop
import me.ri3d.welle.net.PaperNames
import me.ri3d.welle.net.PaperWeb
import me.ri3d.welle.net.RadioDns
import me.ri3d.welle.net.dab
import me.ri3d.welle.net.paperParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class LogoStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val time = 1_800_000_000_000L
    private val loop = PaperLoop()
    private val web = PaperWeb()
    private val names = PaperNames()
    private val library = Library(null)
    private val storage = PaperStorage()
    private val place by lazy { File(temporary.root, "logos") }
    private val dns by lazy { RadioDns(web, names, loop, File(temporary.root, "cache"), { Quality.MEDIUM }, { time }, ::paperParser, { it.run() }) }

    private val three = dab("SWR3", 0xD3A3, 0x10EA)
    private val one = dab("SWR1", 0xD301, 0x10EA)
    private val radio = Station.web("Radio", "http://a.example.de/live", "http://a.example.de/icon.png")
    private val picture = "http://epg.example.de/logos/swr3_600.png"

    /** Holds work back until the test wants it done. */
    private class Pile : Executor {
        val tasks = ArrayList<Runnable>()
        var isOpen = true

        override fun execute(task: Runnable) {
            if (isOpen) task.run() else tasks += task
        }

        fun run() {
            while (tasks.isNotEmpty()) tasks.removeAt(0).run()
        }
    }

    private val shelf = Pile()
    private val desk = Pile()
    private val outside = Pile()

    /** Every text is a picture, unless it says "bad". */
    private object PaperMaker : LogoMaker {
        override fun make(open: () -> InputStream, least: Int): ByteArray? {
            val text = open().use { it.readBytes() }.decodeToString()
            return if ("bad" in text) null else "logo of $text".toByteArray()
        }

        override fun read(file: File): Bitmap? = if (!file.isFile || "bad" in file.readText()) null
        else Bitmap::class.java.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
    }

    private class PaperStorage : Storage {
        var saved: ByteArray? = null
        override val hasUsb = false
        override fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit) {
            saved = ByteArrayOutputStream().also(write).toByteArray()
            done("$folder/$name")
        }
    }

    private class Picked(private val content: ByteArray, override val name: String = "file") : PickedFile {
        constructor(text: String) : this(text.toByteArray())

        override fun open(): InputStream = content.inputStream()
    }

    private fun store() = LogoStore(place, library, LogoSource(dns, web, pauseMs = 0), storage, loop, PaperMaker, { time }, shelf, desk, outside)

    /** A store that has been running for a while. */
    private fun settled() = store().also { loop.pass(30_000) }

    private fun publish() {
        for (sid in listOf("d3a3", "d301")) names.aliases["0.$sid.10ea.de0.dab.radiodns.org"] = "deswr.radiodns.example.de"
        names.services["_radioepg._tcp.deswr.radiodns.example.de"] = listOf(Names.Host("epg.example.de", 80))
        web.put("http://epg.example.de/radiodns/spi/3.1/SI.xml", PaperDocuments.SI)
        web.put(picture, "SWR3")
    }

    private fun files() = place.list().orEmpty().sorted().associateWith { File(place, it).readText() }

    @Test
    fun `loads a logo in the background and tells when it is there`() {
        library.add(three)
        place.mkdirs()
        File(place, "dab-d3a3.png").writeText("SWR3")
        shelf.isOpen = false
        val store = store()
        val told = ArrayList<String>()
        store.changes += { told += it }
        assertNull(store[three])
        assertEquals("one for the list and one for the logo", 2, shelf.tasks.size)
        assertNull(store[three])
        shelf.run()
        assertTrue(told.isEmpty())
        loop.run()
        assertEquals(listOf(three.id), told)
        val logo = store[three]
        assertNotNull(logo)
        assertSame(logo, store[three])
        assertTrue(store.has(three.id))
        assertFalse(store.has(one.id))
        assertNull(store[one])
        assertTrue("there is nothing to look for", shelf.tasks.isEmpty())
    }

    @Test
    fun `takes a picture of the listener`() {
        library.add(three)
        val store = settled()
        val answers = ArrayList<Boolean>()
        store.set(three.id, Picked("mine")) { answers += it }
        loop.run()
        assertEquals(listOf(true), answers)
        assertNotNull(store[three])
        assertEquals(mapOf("dab-d3a3.own.png" to "logo of mine"), files())
        store.set(three.id, Picked("bad")) { answers += it }
        store.set(three.id, object : PickedFile {
            override val name = "gone.png"
            override fun open() = throw SecurityException("Not allowed any more")
        }) { answers += it }
        loop.run()
        assertEquals(listOf(true, false, false), answers)
        assertEquals("the old one stays", mapOf("dab-d3a3.own.png" to "logo of mine"), files())
        assertNotNull(store[three])
    }

    @Test
    fun `the last decision of the listener counts`() {
        library.add(three)
        val store = settled()
        desk.isOpen = false
        val answers = ArrayList<Boolean>()
        store.set(three.id, Picked("first")) { answers += it }
        store.remove(three.id)
        desk.run()
        loop.run()
        assertFalse(store.has(three.id))
        assertEquals(listOf("dab-d3a3.none"), files().keys.toList())
        store.remove(three.id)
        store.set(three.id, Picked("second")) { answers += it }
        desk.run()
        loop.run()
        assertTrue(store.has(three.id))
        assertEquals(mapOf("dab-d3a3.own.png" to "logo of second"), files())
        assertEquals(listOf(false, true), answers)
    }

    @Test
    fun `does not show a logo that was removed while it was read`() {
        library.add(three)
        place.mkdirs()
        File(place, "dab-d3a3.png").writeText("SWR3")
        val store = settled()
        shelf.isOpen = false
        assertNull(store[three])
        shelf.run()
        store.remove(three.id)
        loop.run()
        assertNull(store[three])
        assertFalse(store.has(three.id))
        assertNull(store()[three])
    }

    @Test
    fun `downloads the logos of all stations`() {
        publish()
        web.put(radio.icon, "Radio")
        val mine = dab("Meiner", 0xD400, 0x10EA)
        val none = Station.web("Ohne Bild", "http://b.example.de/live")
        for (station in listOf(three, one, radio, mine, none)) library.add(station)
        val store = store()
        store.set(mine.id, Picked("mine")) {}
        loop.run()
        outside.isOpen = false
        val steps = ArrayList<LogoLoad>()
        store.loadChanges += { steps += it }
        store.download()
        assertEquals(LogoLoad(true, 0, 5, 0, library.stations.associate { it.id to LogoNote.WAITING }), store.load)
        store.download()
        assertEquals("one download at a time", 3, outside.tasks.size)
        outside.run()
        loop.run()
        val notes = mapOf(
            three.id to LogoNote.SET, one.id to LogoNote.NOT_FOUND, radio.id to LogoNote.SET,
            mine.id to LogoNote.SET, none.id to LogoNote.NOT_FOUND,
        )
        assertEquals(LogoLoad(false, 5, 5, 3, notes), store.load)
        assertEquals((0..5).toList(), steps.map { it.done })
        assertEquals(mapOf("dab-d3a3.png" to "logo of SWR3", "dab-d400.own.png" to "logo of mine", "${LogoFolder.key(radio.id)}.png" to "logo of Radio"), files())
        assertNotNull(store[three])
    }

    @Test
    fun `takes the next picture when the best one is none`() {
        publish()
        web.put(picture, "bad")
        web.put("http://epg.example.de/logos/swr3_128.png", "small")
        library.add(three)
        val store = store()
        store.download()
        loop.run()
        assertEquals(LogoNote.SET, store.load.notes[three.id])
        assertEquals(mapOf("dab-d3a3.png" to "logo of small"), files())
    }

    @Test
    fun `tries once more when a connection breaks`() {
        library.add(radio)
        val store = store()
        var isBroken = true
        web.put(radio.icon) {
            if (isBroken) throw java.io.EOFException().also { isBroken = false }
            web.reply("Radio".byteInputStream())
        }
        store.download()
        loop.run()
        assertEquals(LogoNote.SET, store.load.notes[radio.id])
        web.asked.clear()
        web.put(radio.icon) { throw java.io.EOFException() }
        store.download()
        loop.run()
        assertEquals("but not forever", 2, web.asked.size)
        assertEquals("and the old logo is still good", LogoNote.SET, store.load.notes[radio.id])
    }

    @Test
    fun `keeps an old logo when there is no new one`() {
        library.add(radio)
        place.mkdirs()
        File(place, "${LogoFolder.key(radio.id)}.png").writeText("old")
        val store = settled()
        store.download()
        loop.run()
        assertEquals(LogoNote.SET, store.load.notes[radio.id])
        assertEquals("old", files().values.single())
    }

    @Test
    fun `can be stopped and started again`() {
        web.put(radio.icon, "Radio")
        for (station in listOf(three, one, radio)) library.add(station)
        val store = store()
        loop.run()
        outside.isOpen = false
        store.download()
        store.stopDownload()
        assertEquals(LogoLoad(false, 0, 3, 0, emptyMap()), store.load)
        outside.run()
        loop.run()
        assertEquals("nothing goes on in secret", LogoLoad(false, 0, 3, 0, emptyMap()), store.load)
        assertTrue(web.asked.isEmpty())
        store.stopDownload()
        store.download()
        outside.run()
        loop.run()
        assertEquals(3, store.load.done)
        assertEquals(1, store.load.logos)
        assertFalse(store.load.running)
    }

    @Test
    fun `does not overrule the listener`() {
        web.put(radio.icon, "Radio")
        library.add(radio)
        val store = settled()
        assertTrue("it came by itself", store.has(radio.id))
        outside.isOpen = false
        store.download()
        store.remove(radio.id)
        outside.run()
        loop.run()
        assertFalse(store.has(radio.id))
        assertEquals(listOf(".none"), files().keys.map { it.substring(it.indexOf('.')) })
        store.download()
        outside.run()
        loop.run()
        assertTrue("but a download after that was wanted", store.has(radio.id))
    }

    @Test
    fun `stops a download when the network is gone`() {
        names.isDown = true
        web.isDown = true
        for (station in listOf(three, one, radio)) library.add(station)
        val store = store()
        store.download()
        loop.run()
        assertEquals("nobody can say that there is no logo", LogoLoad(false, 0, 3, 0, emptyMap()), store.load)
    }

    @Test
    fun `does not mind an empty list`() {
        val store = store()
        store.download()
        assertEquals(LogoLoad(), store.load)
        var name: String? = "?"
        store.savePack { name = it }
        assertNull(name)
    }

    @Test
    fun `loads the icons of web stations by itself`() {
        library.add(radio)
        web.put(radio.icon, "Radio")
        val store = store()
        loop.pass(5_000)
        assertTrue("the radio comes first", web.asked.isEmpty())
        loop.pass(20_000)
        assertNotNull(store[radio])
        val broken = List(5) { Station.web("Radio $it", "http://a.example.de/$it", "http://a.example.de/$it.png") }
        outside.isOpen = false
        web.asked.clear()
        for (station in broken) library.add(station)
        library.add(three)
        assertEquals("two at a time", 2, outside.tasks.size)
        while (outside.tasks.isNotEmpty()) {
            assertTrue(outside.tasks.size <= 2)
            outside.run()
            loop.run()
        }
        assertEquals(broken.map { it.icon }.toSet(), web.asked.toSet())
        library.add(one)
        loop.pass(600_000)
        assertEquals("what failed is not tried again", 5, web.asked.size)
        assertTrue(outside.tasks.isEmpty())
        store.remove(radio.id)
        library.add(radio)
        assertTrue("what was removed does not come back", outside.tasks.isEmpty())
    }

    @Test
    fun `reads what the screen shows now before what was scrolled past`() {
        place.mkdirs()
        for (station in listOf(three, one, radio)) {
            library.add(station)
            File(place, "${LogoFolder.key(station.id)}.png").writeText(station.name)
        }
        val store = settled()
        val told = ArrayList<String>()
        store.changes += { told += it }
        shelf.isOpen = false
        for (station in listOf(three, one, radio, three)) assertNull(store[station])
        shelf.run()
        loop.run()
        assertEquals("it was scrolled back to the first one", listOf(three.id, radio.id, one.id), told)
    }

    @Test
    fun `does not ask at every start for an icon that is of no use`() {
        web.put(radio.icon, "bad")
        library.add(radio)
        settled()
        assertEquals(listOf(radio.icon), web.asked)
        web.asked.clear()
        settled()
        assertTrue("not at the next start", web.asked.isEmpty())

        // Another address may lead to a better one.
        library.remove(radio.id)
        library.add(radio.copy(icon = "http://a.example.de/new.png"))
        settled()
        assertEquals(listOf("http://a.example.de/new.png"), web.asked)

        // The listener asks for it.
        web.put("http://a.example.de/new.png", "Radio")
        val store = settled()
        assertFalse(store.has(radio.id))
        store.download()
        loop.run()
        assertTrue(store.has(radio.id))
        assertEquals(listOf(LogoFolder.key(radio.id) + ".png"), files().keys.toList())
    }

    @Test
    fun `asks again after a week`() {
        web.put(radio.icon, "bad")
        library.add(radio)
        settled()
        web.asked.clear()
        File(place, LogoFolder.key(radio.id) + ".missing").setLastModified(time - 8 * 86_400_000L)
        web.put(radio.icon, "Radio")
        assertTrue(settled().has(radio.id))
    }

    @Test
    fun `asks again at the next start when the server was only busy`() {
        web.put(radio.icon, ByteArray(0), status = 503)
        library.add(radio)
        assertFalse(settled().has(radio.id))
        web.put(radio.icon, "Radio")
        assertTrue(settled().has(radio.id))
    }

    @Test
    fun `waits for the network with the icons`() {
        library.add(radio)
        web.put(radio.icon, "Radio")
        names.isDown = true
        web.isDown = true
        val store = settled()
        assertFalse(store.has(radio.id))
        names.isDown = false
        web.isDown = false
        loop.pass(120_000)
        assertTrue(store.has(radio.id))
    }

    @Test
    fun `gives its logos away and takes them back`() {
        web.put(radio.icon, "Radio")
        library.add(three)
        library.add(radio)
        val store = settled()
        store.set(three.id, Picked("SWR3")) {}
        loop.run()
        var name: String? = null
        store.savePack { name = it }
        assertEquals("DOCUMENTS/welle-logos.zip", name)
        store.remove(three.id)
        store.remove(radio.id)
        var count: Int? = null
        store.openPack(Picked(storage.saved!!)) { count = it }
        assertNull("not before the main thread has time", count)
        loop.run()
        assertEquals(2, count)
        assertNotNull(store[three])
        assertEquals(setOf("logo of logo of SWR3", "logo of logo of Radio"), files().values.toSet())
        store.openPack(Picked("no pack")) { count = it }
        loop.run()
        assertNull(count)
    }

    @Test
    fun `gives its logos away right after the start`() {
        library.add(three)
        place.mkdirs()
        File(place, "dab-d3a3.png").writeText("SWR3")
        shelf.isOpen = false
        var name: String? = null
        store().savePack { name = it }
        assertEquals("DOCUMENTS/welle-logos.zip", name)
        assertEquals(setOf("dab-d3a3.png"), LogoPack(storage.saved!!::inputStream).match(library.stations)!!.keys)
    }

    @Test
    fun `counts what came before a pack broke off`() {
        library.add(three)
        library.add(one)
        val store = settled()
        for (station in listOf(one, three)) store.set(station.id, Picked(station.name)) {}
        loop.run()
        store.savePack {}
        val pack = storage.saved!!
        var count: Int? = -1
        store.openPack(Picked(pack.copyOf(String(pack, Charsets.ISO_8859_1).indexOf("logo of SWR3") + 5))) { count = it }
        loop.run()
        assertEquals(1, count)
    }

    @Test
    fun `forgets what it was reading when a backup came`() {
        library.add(three)
        place.mkdirs()
        val refused = File(place, "dab-d3a3.none").apply { createNewFile() }
        shelf.isOpen = false
        val store = store()
        shelf.run()
        refused.delete()
        File(place, "dab-d3a3.own.png").writeText("SWR3")
        store.reload()
        shelf.run()
        loop.run()
        assertTrue(store.has(three.id))
    }

    @Test
    fun `reads everything again after a backup`() {
        library.add(three)
        val store = settled()
        store.set(three.id, Picked("mine")) {}
        loop.run()
        val before = store[three]
        File(place, "dab-d3a3.own.png").delete()
        File(place, "dab-d301.png").writeText("SWR1")
        library.add(one)
        store.reload()
        loop.run()
        assertNotNull(before)
        assertFalse(store.has(three.id))
        assertNull(store[three])
        assertTrue(store.has(one.id))
        store[one]
        loop.run()
        assertNotNull(store[one])
    }

    @Test
    fun `gets along with real threads`() {
        publish()
        val stations = List(60) { Station.web("Radio $it", "http://a.example.de/$it", "http://a.example.de/$it.png") }
        for (station in stations + three) library.add(station)
        for (station in stations.filterIndexed { i, _ -> i % 3 != 0 }) web.put(station.icon, station.name)
        val pools = listOf(Executors.newSingleThreadExecutor(), Executors.newSingleThreadExecutor(), Executors.newCachedThreadPool())
        val store = LogoStore(place, library, LogoSource(dns, web, pauseMs = 0), storage, loop, PaperMaker, { time }, pools[0], pools[1], pools[2])
        store.download()
        loop.runUntil { !store.load.running }
        assertEquals(61, store.load.done)
        assertEquals(41, store.load.logos)
        assertEquals(41, files().keys.count { it.endsWith(".png") })
        pools.forEach { it.shutdown() }
    }
}
