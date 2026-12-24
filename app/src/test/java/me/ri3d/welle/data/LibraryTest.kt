package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryTest {
    @get:Rule val folder = TemporaryFolder()

    private val home = Spot(194064, 0x10BC, "Berlin")
    private val away = Spot(202928, 0x10CD, "Hamburg")

    private fun dab(sid: Int, name: String, vararg spots: Spot = arrayOf(home)) =
        Station(Station.dabId(sid), name, Source.DAB, sid = sid, spots = spots.toList())

    private val fritz = dab(0xD332, "Fritz")
    private val eins = dab(0xD331, "radioeins")
    private val web = Station.web("Radio Paradise", "http://stream.example/aac")

    private fun library(vararg stations: Station) = Library(null).apply { stations.forEach(::add) }

    @Test
    fun `stations are in the order of the alphabet, whatever their capitals and accents`() {
        val library = library(dab(3, "Zoo"), dab(1, "énergy"), dab(4, "alpha"), dab(2, "Echo"))
        assertEquals(listOf("alpha", "Echo", "énergy", "Zoo"), library.stations.map { it.name })
    }

    @Test
    fun `a station has one place among the presets`() {
        val library = library(fritz, eins)
        library.setPreset(0, fritz.id)
        library.setPreset(4, fritz.id)
        assertNull(library.presets[0])
        assertEquals(4, library.slotOf(fritz.id))
        assertEquals(0, library.freeSlot(18))
        assertEquals(-1, library.slotOf(null))
    }

    @Test
    fun `no free place among those that show`() {
        val library = library(fritz, eins)
        library.setPreset(0, fritz.id)
        assertEquals(-1, library.freeSlot(1))
    }

    @Test
    fun `a moved preset pushes those in between aside`() {
        val library = library(*Array(4) { dab(it + 1, "S$it") })
        repeat(4) { library.setPreset(it, Station.dabId(it + 1)) }
        library.movePreset(0, 2)
        assertEquals(listOf("dab:2", "dab:3", "dab:1", "dab:4", null), library.presets.take(5))
        library.movePreset(2, 0)
        assertEquals(listOf("dab:1", "dab:2", "dab:3", "dab:4", null), library.presets.take(5))
    }

    @Test
    fun `renewing keeps presets that were not found, and web stations`() {
        val library = library(fritz, eins, web)
        library.setPreset(0, fritz.id)
        assertEquals(1, library.merge(listOf(dab(0xD333, "rbb 88.8")), ScanMode.RENEW))
        assertEquals(listOf("Fritz", "Radio Paradise", "rbb 88.8"), library.stations.map { it.name })
        assertTrue(library[fritz.id]!!.missing)
        assertEquals(0, library.slotOf(fritz.id))
    }

    @Test
    fun `a missing station goes with its preset, and comes back with a scan`() {
        val library = library(fritz, eins)
        library.setPreset(0, fritz.id)
        library.setPreset(1, eins.id)
        library.merge(emptyList(), ScanMode.RENEW)
        library.clearSlot(0)
        assertNull(library[fritz.id])
        library.merge(listOf(eins), ScanMode.RENEW)
        assertFalse(library[eins.id]!!.missing)
    }

    @Test
    fun `a missing station goes when another one takes its place`() {
        val library = library(fritz, eins)
        library.setPreset(0, fritz.id)
        library.merge(listOf(eins), ScanMode.RENEW)
        library.setPreset(3, fritz.id)
        assertTrue(library[fritz.id]!!.missing)
        library.setPreset(3, eins.id)
        assertNull(library[fritz.id])
        assertEquals(listOf(eins.id), library.presets.filterNotNull())
    }

    @Test
    fun `adding takes nothing away, not even a frequency`() {
        val library = library(fritz, eins)
        val fresh = library.merge(listOf(dab(0xD332, "Fritz", away), dab(9, "NDR 2", away)), ScanMode.ADD)
        assertEquals(1, fresh)
        assertEquals(listOf("Fritz", "NDR 2", "radioeins"), library.stations.map { it.name })
        assertEquals(listOf(away, home), library[fritz.id]!!.spots)
        library.merge(listOf(fritz), ScanMode.ADD)
        assertEquals(listOf(home, away), library[fritz.id]!!.spots)
    }

    @Test
    fun `renewing forgets old frequencies`() {
        val library = library(fritz)
        library.merge(listOf(dab(0xD332, "Fritz", away)), ScanMode.RENEW)
        assertEquals(listOf(away), library[fritz.id]!!.spots)
    }

    @Test
    fun `starting over clears the presets but leaves web stations`() {
        val library = library(fritz, eins, web)
        library.setPreset(0, fritz.id)
        library.setPreset(1, web.id)
        library.merge(listOf(eins), ScanMode.START_OVER)
        assertEquals(listOf("Radio Paradise", "radioeins"), library.stations.map { it.name })
        assertTrue(library.presets.all { it == null })
    }

    @Test
    fun `songs are kept once, the newest first`() {
        val library = library()
        library.keep(Song("Blue Monday", "New Order", "radioeins", 1))
        library.keep(Song("Night Drive", "", "Fritz", 2))
        library.keep(Song("Blue Monday", "New Order", "Fritz", 3))
        assertEquals(listOf("Blue Monday" to 3L, "Night Drive" to 2L), library.songs.map { it.title to it.at })
        assertTrue(library.isKept(Song("Night Drive", "", "elsewhere", 9)))
        library.forget(library.songs[1])
        assertEquals(1, library.songs.size)
    }

    @Test
    fun `everything is there again after a restart`() {
        val file = File(folder.root, "library.json")
        val first = Library(file)
        first.add(fritz.copy(ecc = 0xE0, scids = 1, plus = false, kbps = 96, spots = listOf(home, away)))
        first.add(web.copy(icon = "http://stream.example/icon.png"))
        first.setPreset(5, web.id)
        first.keep(Song("Blue Monday", "New Order", "radioeins", 1_766_000_000_000))
        val second = Library(file).apply { load() }
        assertEquals(first.stations, second.stations)
        assertEquals(first.presets, second.presets)
        assertEquals(first.songs, second.songs)
    }

    @Test
    fun `a damaged file is set aside and changes nothing`() {
        val file = File(folder.root, "library.json")
        for (text in listOf("", "{", "[]", """{"stations":[],"presets":[],"songs":[{"artist":"x"}]}""", """{"stations":[{"id":"dab:1"}],"presets":[]}""", """{"stations":[{"id":"\uzzzz"}]}""", """{"a":""" + "[".repeat(50_000))) {
            file.writeText(text)
            val library = Library(file).apply { load() }
            assertTrue(library.stations.isEmpty())
            assertFalse("still there: ${text.take(50)}", file.exists())
            assertEquals(text, File(file.path + ".damaged").readText())
        }
    }

    @Test
    fun `a file that cannot be read does not keep the radio from starting`() {
        val unreadable = object : File(folder.root.path) {
            override fun isFile() = true
            override fun renameTo(dest: File) = false
        }
        val library = Library(unreadable).apply { load() }
        assertTrue(library.stations.isEmpty())
    }

    @Test
    fun `stations that cannot be saved are there as long as the app runs`() {
        val library = Library(File(folder.root, "nowhere/library.json"))
        library.add(fritz)
        assertEquals(listOf(fritz), library.stations)
    }

    @Test
    fun `a preset without its station is a free place`() {
        val library = library(fritz)
        library.setPreset(0, fritz.id)
        library.setPreset(1, "dab:gone")
        val copy = Library(null).apply { read(library.write()) }
        assertEquals(listOf(fritz.id, null), copy.presets.take(2))
    }
}
