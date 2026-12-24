package me.ri3d.welle.data

import me.ri3d.welle.look.HandLoop
import me.ri3d.welle.look.utc
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FileBackupsTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val loop = HandLoop()
    private val library = Library(null)
    private val prefs = Prefs(Prefs.Memory())
    private val themes by lazy { File(temporary.root, "looks") }
    private var logos: File? = null
    private val logosFolder by lazy { File(temporary.root, "logos") }
    private val picture by lazy { File(temporary.root, "own") }
    private val now get() = utc("2026-12-24 12:00") + loop.now

    private val saved = LinkedHashMap<String, ByteArray>()
    private var storageWorks = true
    private val storage = object : Storage {
        override val hasUsb = true
        override fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit) {
            // The files are written a little later, as on another thread.
            loop.later(50) {
                if (storageWorks) saved["$folder/$name"] = ByteArrayOutputStream().also(write).toByteArray()
                done(name.takeIf { storageWorks })
            }
        }
    }
    private var search: () -> List<BackupSearch.Found> = { saved.map { (name, bytes) -> BackupSearch.Found(picked(bytes, name), 0, name.startsWith("USB")) } }

    private val backups by lazy { make { loop.post(it) } }

    private fun make(work: (() -> Unit) -> Unit) =
        FileBackups(library, prefs, themes, logos ?: logosFolder, picture, storage, loop, { now }, { search() }, work)

    private fun picked(bytes: ByteArray, fileName: String = "a.zip") = object : PickedFile {
        override val name = fileName
        override fun open(): InputStream = ByteArrayInputStream(bytes)
    }

    private val station = Station("dab:d3a3", "radioeins", Source.DAB, 0xD3A3, 0xE0, 0, true, 72, listOf(Spot(194064, 4283, "rbb")))
    private val web = Station.web("Groove Salad", "http://ice1.somafm.com/groovesalad-128-mp3", "http://somafm.com/x.png")

    private fun fill() {
        library.add(station)
        library.add(web)
        library.setPreset(0, web.id)
        library.setPreset(7, station.id)
        library.keep(Song("Title", "Artist", "radioeins", 5))
        prefs.volume = 80
        prefs.theme = "classic-dials/Ivory/Walnut"
        prefs.wheel = "NEXT=87"
        prefs.paused = true
        write(themes, "classic-dials.json" to "a theme")
        write(logosFolder, "dab_d3a3.png" to "logo one", "web_1.png" to "logo two", "web_9.png.new" to "half")
        picture.writeText("a picture")
        prefs.ownPicture = 1
    }

    private fun write(folder: File, vararg files: Pair<String, String>) {
        folder.mkdirs()
        for ((name, text) in files) File(folder, name).writeText(text)
    }

    /** All that a backup brings back, for comparing. */
    private fun state(): String {
        fun files(folder: File) = folder.listFiles().orEmpty().filter { !it.name.endsWith(".new") }.sortedBy { it.name }.map { it.name to it.readText() }
        val settings = (prefs.all() - "ownPicture").toSortedMap()
        val stations = library.write().run { "${getJSONArray("stations")} ${getJSONArray("presets")} ${getJSONArray("songs")}" }
        return listOf(settings, stations, files(themes), files(logosFolder), if (picture.exists()) picture.readText() else null).joinToString("\n")
    }

    private fun settle() = loop.turn(1000)

    private fun save(toUsb: Boolean = false): Boolean? {
        var ok: Boolean? = null
        backups.save(toUsb) { ok = it }
        settle()
        return ok
    }

    private fun restore(bytes: ByteArray): Boolean? {
        var ok: Boolean? = null
        backups.restore(Backup(picked(bytes), 0, 0, 0, false)) { ok = it }
        settle()
        return ok
    }

    private fun check(bytes: ByteArray): Backup? {
        var backup: Backup? = null
        backups.check(picked(bytes)) { backup = it }
        settle()
        return backup
    }

    private fun entries(bytes: ByteArray): LinkedHashMap<String, ByteArray> {
        val all = LinkedHashMap<String, ByteArray>()
        val zip = ZipInputStream(ByteArrayInputStream(bytes))
        while (true) all[(zip.nextEntry ?: break).name] = zip.readBytes()
        return all
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, bytes) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
            }
        }
        return out.toByteArray()
    }

    /** A good backup with some of its files changed. */
    private fun changed(vararg files: Pair<String, String?>): ByteArray {
        val all = entries(saved.values.first())
        for ((name, text) in files) if (text == null) all.remove(name) else all[name] = text.toByteArray()
        return zip(all)
    }

    @Test
    fun bringsEverythingBack() {
        fill()
        val before = state()
        assertEquals(true, save())
        assertEquals(listOf("DOCUMENTS/welle-backup-2026-12-24.zip"), saved.keys.toList())
        assertEquals("${utc("2026-12-24 12:00")}", prefs.lastBackup)

        // Another life goes by.
        library.remove(web.id)
        library.add(Station.web("Other", "http://other"))
        library.setPreset(3, Station.webId("http://other"))
        prefs.volume = 10
        prefs.clock = false
        prefs.paused = false
        prefs.lastBackup = "7"
        prefs.heardLately = "194064"
        write(themes, "classic-dials.json" to "changed", "new.json" to "new")
        write(logosFolder, "web_1.png" to "changed", "web_2.png" to "new")
        picture.writeText("another picture")

        val order = ArrayList<String>()
        backups.restored += { order += "files, volume ${prefs.volume}, ${library.stations.size} stations, " + File(logosFolder, "web_1.png").readText() }
        library.changes += { order += "library" }
        assertEquals(true, restore(saved.values.first()))
        assertEquals(listOf("files, volume 10, 2 stations, logo two", "library"), order)
        assertEquals("7", prefs.lastBackup)
        assertFalse("whether the radio is silent now has nothing to do with a backup", prefs.paused)
        assertEquals("the car may be somewhere else", "194064", prefs.heardLately)
        assertEquals("the screen has to read the picture again", 2, prefs.ownPicture)
        prefs.lastBackup = ""
        prefs.heardLately = ""
        prefs.paused = true
        assertEquals(before, state())
        assertEquals("nothing else is left lying around", listOf("logos", "looks", "own"), temporary.root.list()!!.sorted())
    }

    @Test
    fun theNoteComesFirstAndTheLibraryLast() {
        fill()
        save()
        val files = entries(saved.values.first())
        assertEquals(
            listOf("backup.json", "themes/classic-dials.json", "picture", "logos/dab_d3a3.png", "logos/web_1.png", "library.json"),
            files.keys.toList(),
        )
        val note = JSONObject(String(files.getValue("backup.json")))
        assertEquals(2, note.getInt("stations"))
        assertEquals(2, note.getInt("presets"))
        assertEquals(2, note.getInt("version"))
        assertEquals(utc("2026-12-24 12:00"), note.getLong("date"))
        assertEquals(setOf("volume", "theme", "wheel"), note.getJSONObject("settings").keys().asSequence().toSet())
    }

    @Test
    fun aBackupOfNothingIsOneToo() {
        val empty = state()
        assertEquals(true, save())
        fill()
        assertEquals(true, restore(saved.values.first()))
        prefs.paused = false
        prefs.lastBackup = ""
        assertEquals(empty, state())
    }

    @Test
    fun tellsWhenItCouldNotBeSaved() {
        storageWorks = false
        assertEquals(false, save())
        assertEquals("", prefs.lastBackup)
        storageWorks = true
        assertEquals(true, save(toUsb = true))
        assertEquals(listOf("USB/welle-backup-2026-12-24.zip"), saved.keys.toList())
        assertEquals("shows the new one at once", listOf(true), backups.found.map { it.onUsb })
    }

    @Test
    fun findsTheNewestFirst() {
        fill()
        val told = ArrayList<Int>()
        backups.changes += { told += it.size }
        val files = (1..45).map { day ->
            val note = """{"version":2,"date":${day * 1000},"stations":$day,"presets":3,"settings":{}}"""
            BackupSearch.Found(picked(zip(mapOf("backup.json" to note.toByteArray())), "$day.zip"), 0, onUsb = day % 2 == 0)
        }
        val others = listOf("no zip".toByteArray(), zip(mapOf("a" to ByteArray(9))), zip(mapOf("backup.json" to "{}".toByteArray())), ByteArray(0))
        val broken = object : PickedFile {
            override val name = "broken.zip"
            override fun open(): InputStream = throw IOException("unplugged")
        }
        search = { (others.map(::picked) + broken).map { BackupSearch.Found(it, 0, false) } + files.take(30).shuffled() + files[0] }
        backups.look()
        settle()
        assertEquals((30 downTo 11).map { it * 1000L }, backups.found.map { it.at })
        assertEquals(Backup(files[29].file, 30_000, 30, 3, true), backups.found[0])
        assertEquals(listOf(20), told)

        search = { throw IllegalStateException("the media store has a bad day") }
        backups.look()
        settle()
        assertEquals(emptyList<Backup>(), backups.found)
    }

    @Test
    fun aLookReadsOnlyTheBeginning() {
        fill()
        File(logosFolder, "big.png").writeBytes(ByteArray(2_000_000).also(Random(1)::nextBytes))
        save()
        val bytes = saved.values.first()
        var read = 0
        val counted = object : PickedFile {
            override val name = "a.zip"
            override fun open(): InputStream = object : FilterInputStream(ByteArrayInputStream(bytes)) {
                override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { read += maxOf(it, 0) }
            }
        }
        var backup: Backup? = null
        backups.check(counted) { backup = it }
        settle()
        assertEquals(Backup(counted, utc("2026-12-24 12:00"), 2, 2, false), backup)
        assertTrue("$read of ${bytes.size}", bytes.size > 1_000_000 && read <= 16_384)
    }

    @Test
    fun refusesWhatIsNoGoodBackup() {
        fill()
        save()
        library.add(Station.web("Other", "http://other"))
        val before = state()
        val note = """{"version":2,"date":1,"stations":1,"presets":1,"settings":{}}"""
        val bad = mapOf(
            "newer" to changed("backup.json" to note.replace(":2,", ":3,")),
            "without a version" to changed("backup.json" to note.replace("version", "v")),
            "with a damaged note" to changed("backup.json" to note.dropLast(3)),
            "without a note" to changed("backup.json" to null),
            "without a library" to changed("library.json" to null),
            "with a newer library" to changed("library.json" to """{"version":3,"stations":[],"presets":[]}"""),
            "with half a library" to changed("library.json" to """{"version":2,"stations":[]}"""),
            "with a wrong station" to changed("library.json" to """{"version":2,"stations":[{"id":"dab:1"}],"presets":[]}"""),
            "with a station whose id is a path" to changed(
                "library.json" to """{"version":2,"stations":[{"id":"web:../../x","name":"x","url":"http://x"}],"presets":[]}""",
            ),
            "with a deep library" to changed("library.json" to "[".repeat(100_000)),
            "with a huge library" to changed("library.json" to " ".repeat(4_000_001)),
            "leading up" to changed("logos/../../files/x" to "x"),
            "leading up at the start" to changed("../x" to "x"),
            "leading up with backslashes" to changed("logos\\..\\x" to "x"),
            "leading to the root" to changed("/data/x" to "x"),
            "with a file for a folder" to changed("logos/." to "x"),
            "with too many files" to changed(*Array(5001) { "junk/$it" to "" }),
            "no zip" to ByteArray(5000) { 7 },
            "empty" to ByteArray(0),
        )
        for ((what, bytes) in bad) {
            assertEquals(what, false, restore(bytes))
            assertEquals(what, before, state())
            assertEquals(what, listOf("logos", "looks", "own"), temporary.root.list()!!.sorted())
        }
        assertNull(check(bad.getValue("newer")))
        assertNull(check(bad.getValue("no zip")))
        assertNull(check(bad.getValue("without a note")))
        assertEquals(1, check(changed("backup.json" to note))?.stations)
    }

    @Test
    fun leavesOutWhatDoesNotBelongInABackup() {
        fill()
        val before = state()
        save()
        assertEquals(true, restore(changed("readme.txt" to "hello", "logos/" to "", "logos/deep/x.png" to "x", "other/x" to "x", "__MACOSX/logos/x" to "x")))
        prefs.lastBackup = ""
        assertEquals(before, state())
    }

    @Test
    fun aFileThatWasCutOffChangesNothing() {
        fill()
        save()
        val bytes = saved.values.first()
        val whole = state()
        library.remove(station.id)
        write(logosFolder, "web_1.png" to "changed")
        val before = state()
        var refused = 0
        for (length in 0 until bytes.size step 61) {
            if (restore(bytes.copyOf(length)) == false) {
                refused++
                assertEquals(before, state())
            } else {
                // Only the table of contents at the end is missing.
                assertEquals(whole, state())
                break
            }
        }
        assertTrue("refused $refused times", refused > 10)
    }

    @Test
    fun aFlippedBitIsNoticed() {
        fill()
        save()
        val bytes = saved.values.first()
        val whole = state()
        library.remove(station.id)
        val before = state()
        for (place in bytes.indices step 43) {
            val damaged = bytes.copyOf()
            damaged[place] = (damaged[place].toInt() xor 0x10).toByte()
            if (restore(damaged) == false) assertEquals(before, state())
            else {
                // It hit something without a meaning, or the name of a logo.
                assertEquals(whole.lines().take(2), state().lines().take(2))
                library.remove(station.id)
                fillFiles()
            }
        }
    }

    private fun fillFiles() {
        themes.deleteRecursively()
        logosFolder.deleteRecursively()
        write(themes, "classic-dials.json" to "a theme")
        write(logosFolder, "dab_d3a3.png" to "logo one", "web_1.png" to "logo two")
        picture.writeText("a picture")
    }

    @Test
    fun aFailureInTheMiddleTakesAllBack() {
        logos = object : File(logosFolder.path) {
            override fun renameTo(dest: File) = false
        }
        fill()
        save()
        write(themes, "classic-dials.json" to "changed")
        picture.writeText("changed")
        val before = state()
        var told = 0
        backups.restored += { told++ }
        assertEquals(false, restore(saved.values.first()))
        assertEquals(before, state())
        assertEquals(0, told)
        assertEquals(listOf("logos", "looks", "own"), temporary.root.list()!!.sorted())
    }

    @Test
    fun savingAndRestoringWaitForEachOther() {
        fill()
        save()
        val first = saved.values.first()
        library.remove(web.id)
        val done = ArrayList<String>()
        backups.save(false) { done += "saved $it" }
        backups.restore(Backup(picked(first), 0, 0, 0, false)) { done += "restored $it" }
        backups.save(true) { done += "saved $it" }
        loop.turn(5000)
        assertEquals(listOf("saved true", "restored true", "saved true"), done)
        assertEquals(1, JSONObject(String(entries(saved.getValue("DOCUMENTS/welle-backup-2026-12-24.zip")).getValue("library.json"))).getJSONArray("stations").length())
        assertEquals(2, JSONObject(String(entries(saved.getValue("USB/welle-backup-2026-12-24.zip")).getValue("library.json"))).getJSONArray("stations").length())
    }

    @Test
    fun aRestoreThatWasKilledIsTakenBack() {
        fill()
        save()
        write(themes, "mine.json" to "mine")
        write(logosFolder, "web_1.png" to "changed")
        picture.writeText("changed")
        val before = state()
        killWhileRestoring()
        assertEquals(before, state())
        assertEquals(listOf("logos", "looks", "own"), temporary.root.list()!!.sorted())
    }

    @Test
    fun aRestoreThatWasKilledIsTakenBackToNothing() {
        fill()
        save()
        themes.deleteRecursively()
        logosFolder.deleteRecursively()
        picture.delete()
        val before = state()
        killWhileRestoring()
        assertEquals(before, state())
        assertEquals(0, temporary.root.list()!!.size)
    }

    /** The files are exchanged, but the stations and settings are not loaded yet when the process ends. Then the next one starts. */
    private fun killWhileRestoring() {
        val waiting = ArrayList<() -> Unit>()
        make { waiting += it }.restore(Backup(picked(saved.values.first()), 0, 0, 0, false)) {}
        waiting.single()()
        assertEquals("a picture", picture.readText())
        make {}
    }

    @Test
    fun throwsAwayWhatAKilledProcessDidNotFinish() {
        fill()
        val before = state()
        write(File(temporary.root, "logos.new"), "b.png" to "half")
        write(File(temporary.root, "looks.gone"), "a.json" to "of no use any more")
        File(temporary.root, "own.new").writeText("half")
        make {}
        assertEquals(before, state())
        assertEquals(listOf("logos", "looks", "own"), temporary.root.list()!!.sorted())
    }

    /** Files that say they are larger than they are. */
    @Test
    fun neverSavesMoreThanItCanRead() {
        fill()
        val real = File(logosFolder, "web_1.png")
        logos = object : File(logosFolder.path) {
            override fun listFiles(): Array<File> = Array(5) {
                object : File(real.path) {
                    override fun getName() = "logo$it.png"
                    override fun length() = if (it == 1 || it == 3) 100_000_000L else super.length()
                }
            }
        }
        assertEquals(true, save())
        val names = entries(saved.values.first()).keys.filter { "logo" in it }
        assertEquals("the second large one does not fit, small ones still do", listOf(0, 1, 2, 4).map { "logos/logo$it.png" }, names)
        assertEquals(true, restore(saved.values.first()))

        library.add(station.copy(name = "x".repeat(4_000_000)))
        try {
            BackupZip.write(ByteArrayOutputStream(), BackupNote(1, 1, 1, emptyMap()), library.write(), themes, logosFolder, picture)
            fail()
        } catch (e: IOException) {
            assertEquals("library.json is too long", e.message)
        }
    }
}
