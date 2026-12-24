package me.ri3d.welle.logo

import me.ri3d.welle.logo.LogoFolder.Origin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LogoFolderTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private val place by lazy { File(temporary.root, "files/logos") }
    private val folder by lazy { LogoFolder(place) }
    private fun names() = place.list().orEmpty().sorted()

    @Test
    fun `names files after stations`() {
        assertEquals("dab-d210", LogoFolder.key("dab:d210"))
        assertEquals("---------etc-hosts", LogoFolder.key("../../../etc/hosts"))
        assertTrue(folder.list().isEmpty())
        folder.write("dab:d210", Origin.FOUND, byteArrayOf(1))
        assertEquals(listOf("dab-d210.png"), names())
        assertEquals(mapOf("dab-d210" to Origin.FOUND), folder.list())
    }

    @Test
    fun `has one logo for a station`() {
        folder.write("dab:d210", Origin.FOUND, byteArrayOf(1))
        folder.write("dab:d210", Origin.FOUND, byteArrayOf(2))
        assertEquals(2, folder.find("dab:d210")!!.readBytes().single().toInt())
        assertFalse(folder.isChosen("dab:d210"))
        folder.write("dab:d210", Origin.CHOSEN, byteArrayOf(3))
        assertEquals(listOf("dab-d210.own.png"), names())
        assertTrue(folder.isChosen("dab:d210"))
        folder.refuse("dab:d210")
        assertEquals(listOf("dab-d210.none"), names())
        assertNull(folder.find("dab:d210"))
        assertEquals(mapOf("dab-d210" to Origin.REFUSED), folder.list())
        folder.write("dab:d210", Origin.FOUND, byteArrayOf(4))
        assertEquals(listOf("dab-d210.png"), names())
    }

    @Test
    fun `prefers what the listener chose if a cut left both`() {
        folder.write("dab:d210", Origin.CHOSEN, byteArrayOf(1))
        File(place, "dab-d210.png").writeBytes(byteArrayOf(2))
        assertEquals(mapOf("dab-d210" to Origin.CHOSEN), folder.list())
        assertEquals(1, folder.find("dab:d210")!!.readBytes().single().toInt())
    }

    @Test
    fun `keeps the logos of lost stations for two months`() {
        fun file(name: String, age: Long) = File(place, name).apply {
            parentFile!!.mkdirs()
            writeText("x")
            setLastModified(now - age)
        }
        val here = file("dab-d210.png", 300 * day)
        file("dab-d220.own.png", 59 * day)
        file("dab-d230.png", 61 * day)
        file("dab-d240.none", 61 * day)
        file("dab-d250.png.new", 1 * day)
        val fromTheFuture = file("dab-d260.png", -9000 * day)
        file("unknown.txt", 300 * day)
        folder.sweep(setOf("dab-d210"), now)
        assertEquals(listOf("dab-d210.png", "dab-d220.own.png", "dab-d260.png", "unknown.txt"), names())
        assertEquals("seen today", now, here.lastModified())
        assertEquals(now, fromTheFuture.lastModified())
        folder.sweep(emptySet(), now + 61 * day)
        assertEquals(listOf("unknown.txt"), names())
    }
}
