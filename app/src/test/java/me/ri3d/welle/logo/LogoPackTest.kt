package me.ri3d.welle.logo

import me.ri3d.welle.data.Station
import me.ri3d.welle.net.dab
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LogoPackTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val dlf = dab("Dlf", 0xD210, 0x10BC)
    private val nova = dab("Dlf Nova", 0xD230, 0x10BC)
    private val web = Station.web("Radio Köln", "http://a.example.de/live")

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            for ((name, data) in files) {
                it.putNextEntry(ZipEntry(name))
                it.write(data)
                it.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun index(vararg stations: Triple<String, String, String>) = "index.json" to
        stations.joinToString(",", "{\"stations\":[", "]}") { (id, name, file) -> """{"id":"$id","name":"$name","file":"${file.replace("\\", "\\\\")}"}""" }.toByteArray()

    private fun pack(bytes: ByteArray, most: Long = 1_000_000) = LogoPack(bytes::inputStream, most)

    /** What each station gets, as text. */
    private fun LogoPack.logos(vararg stations: Station): Map<String, String>? {
        val fitting = match(stations.toList()) ?: return null
        val logos = HashMap<String, String>()
        read(fitting.keys) { file, data -> for (station in fitting.getValue(file)) logos[station.name] = String(data) }
        return logos
    }

    @Test
    fun `brings back what it wrote`() {
        val out = ByteArrayOutputStream()
        LogoPack.write(out, listOf(dlf, nova, web)) { station ->
            if (station == nova) null else File(folder.root, station.name).apply { writeText("logo of ${station.name}") }
        }
        assertEquals(mapOf("Dlf" to "logo of Dlf", "Radio Köln" to "logo of Radio Köln"), pack(out.toByteArray()).logos(dlf, nova, web))
    }

    @Test
    fun `leaves out a logo that cannot be read`() {
        val out = ByteArrayOutputStream()
        LogoPack.write(out, listOf(dlf, nova)) { File(folder.root, it.name).apply { if (it.name == "Dlf") writeText("logo") } }
        assertEquals(mapOf("Dlf" to "logo"), pack(out.toByteArray()).logos(dlf, nova))
    }

    @Test
    fun `fits logos by id and then by name`() {
        val pack = pack(
            zip(
                "a.png" to "A".toByteArray(), "b.png" to "B".toByteArray(), "c.png" to "C".toByteArray(),
                index(Triple("dab:d210", "Deutschlandfunk", "a.png"), Triple("dab:1", "DLF", "b.png"), Triple("", "radio koln ", "c.png")),
            ),
        )
        assertEquals(mapOf("Dlf" to "A", "Radio Köln" to "C"), pack.logos(dlf, nova, web))
        assertEquals("the same name on another number", mapOf("Dlf" to "B"), pack.logos(dlf.copy(id = "dab:d2ff")))
        assertEquals("nothing fits", emptyMap<String, String>(), pack.logos(nova))
    }

    @Test
    fun `understands packs made by hand`() {
        val inFolder = index(Triple("dab:d210", "", ".\\bilder\\a.png")).second
        val pack = zip("Logos/" to ByteArray(0), "Logos/index.json" to "\uFEFF".toByteArray() + inFolder, "Logos/bilder/a.png" to "A".toByteArray())
        assertEquals(mapOf("Dlf" to "A"), pack(pack).logos(dlf))
        val withRubbish = """{"stations":[7, null, {"name":"Dlf"}, {"id":"dab:d210","file":"a.png","colour":"blue"}]}"""
        assertEquals(mapOf("Dlf" to "A"), pack(zip("index.json" to withRubbish.toByteArray(), "a.png" to "A".toByteArray())).logos(dlf))
    }

    @Test
    fun `knows what is no pack`() {
        val stations = listOf(dlf)
        assertNull(pack("no zip at all".toByteArray()).match(stations))
        assertNull(pack(ByteArray(0)).match(stations))
        assertNull(pack(zip("a.png" to "A".toByteArray())).match(stations))
        for (json in listOf("", "[]", "{}", "{\"stations\":7}", "\u0000\u0001")) assertNull(pack(zip("index.json" to json.toByteArray())).match(stations))
    }

    @Test
    fun `treats names of files as names only`() {
        val evil = "../../databases/evil.png"
        val pack = pack(zip(index(Triple("dab:d210", "", evil), Triple("dab:d230", "", "/etc/hosts")), evil to "A".toByteArray(), "/etc/hosts" to "B".toByteArray()))
        assertEquals("they only have to be the same", mapOf("Dlf" to "A", "Dlf Nova" to "B"), pack.logos(dlf, nova))
    }

    @Test
    fun `leaves out files that are too large for a logo`() {
        val pack = pack(zip(index(Triple("dab:d210", "", "a"), Triple("dab:d230", "", "b")), "a" to ByteArray(3_100_000), "b" to "B".toByteArray()), most = 4_000_000)
        assertEquals(mapOf("Dlf Nova" to "B"), pack.logos(dlf, nova))
    }

    @Test
    fun `gives up when a few bytes become too many`() {
        val bomb = zip(*Array(20) { "$it" to ByteArray(100_000) }, index(Triple("dab:d210", "", "1")))
        assertFails { pack(bomb).match(listOf(dlf)) }
        val files = zip(*Array(5_001) { "$it" to ByteArray(0) }, index(Triple("dab:d210", "", "1")))
        assertFails { pack(files).match(listOf(dlf)) }
    }

    @Test
    fun `fails when the end is missing`() {
        val random = java.util.Random(1)
        val picture = ByteArray(10_000).also(random::nextBytes)
        val whole = zip(index(Triple("dab:d210", "", "a")), "a" to picture)
        val pack = pack(whole.copyOf(whole.size / 2))
        assertEquals(setOf("a"), pack.match(listOf(dlf))!!.keys)
        assertFails { pack.read(setOf("a")) { _, _ -> } }
        pack(whole).read(setOf("a")) { _, data -> assertArrayEquals(picture, data) }
    }

    private fun assertFails(work: () -> Unit) {
        try {
            work()
        } catch (e: IOException) {
            return
        }
        fail("Nothing was noticed")
    }
}
