package me.ri3d.welle.data

import me.ri3d.welle.look.HandLoop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FolderBrowserTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val loop = HandLoop()
    private val waiting = ArrayList<() -> Unit>()
    private val device by lazy { temporary.newFolder("device") }
    private val stick by lazy { temporary.newFolder("stick") }
    private lateinit var roots: List<FolderBrowser.Root>

    private fun file(path: String) = File(temporary.root, path).apply { parentFile!!.mkdirs(); writeText(name) }

    @Before
    fun fill() {
        roots = listOf(FolderBrowser.Root(device, false), FolderBrowser.Root(stick, true))
        listOf(
            "device/Music/Ä/a.zip", "device/Android/x", "device/LOST.DIR/1", "device/zebra.ZIP", "device/Émile.zip", "device/eva.zip", "device/note.txt",
            "device/zip", "device/.hidden/b.zip", "device/.c.zip", "stick/Welle/backup.zip",
        ).forEach(::file)
    }

    private fun browser(vararg endings: String) = FolderBrowser(endings.toList(), { roots }, loop) { waiting += it }

    /** Lets the background work and the main thread come to rest. */
    private fun settle() {
        while (waiting.isNotEmpty()) waiting.removeAt(0)()
        loop.turn()
    }

    private fun FolderBrowser.Page.names() = folders.map { it.name + "/" } + files.map { it.name }

    @Test
    fun walksDownAndUp() {
        val browser = browser(".zip")
        assertNull(browser.page)
        browser.start()
        settle()
        val top = browser.page!!
        assertEquals(roots, top.roots)
        assertNull(top.folder)
        assertFalse(top.hasUp)
        assertFalse(browser.up())

        browser.open(top.roots[0])
        settle()
        assertEquals(listOf("Android/", "Music/", "Émile.zip", "eva.zip", "zebra.ZIP"), browser.page!!.names())
        assertTrue(browser.page!!.hasUp)
        browser.open(browser.page!!.folders[1])
        settle()
        browser.open(browser.page!!.folders[0])
        settle()
        assertEquals(listOf("a.zip"), browser.page!!.names())
        assertEquals("a.zip", browser.page!!.files[0].open().use { it.readBytes().decodeToString() })
        assertFalse(browser.page!!.files[0].onUsb)

        for (expected in listOf("Music", "device", null)) {
            assertTrue(browser.up())
            settle()
            assertEquals(expected, browser.page!!.folder?.name)
        }
        browser.open(browser.page!!.roots[1])
        settle()
        browser.open(browser.page!!.folders[0])
        settle()
        assertTrue(browser.page!!.files[0].onUsb)
    }

    @Test
    fun startsInTheOnlyPlaceThereIs() {
        roots = roots.take(1)
        val browser = browser("zip")
        browser.start()
        settle()
        assertEquals(device, browser.page!!.folder)
        assertFalse(browser.page!!.hasUp)
        assertFalse(browser.up())
        browser.open(browser.page!!.folders[1])
        settle()
        assertTrue(browser.page!!.hasUp)
        assertTrue(browser.up())
        settle()
        assertEquals(device, browser.page!!.folder)
        assertFalse("still nothing above", browser.page!!.hasUp)
    }

    @Test
    fun showsAllFilesWhenNoEndingIsAskedFor() {
        val browser = browser()
        browser.open(roots[0])
        settle()
        assertEquals(listOf("Émile.zip", "eva.zip", "note.txt", "zebra.ZIP", "zip"), browser.page!!.files.map { it.name })
    }

    @Test
    fun theLastTapCounts() {
        val browser = browser("zip")
        val told = ArrayList<String?>()
        browser.changes += { told += it.folder?.name }
        browser.start()
        browser.open(roots[0])
        browser.open(roots[1])
        settle()
        assertEquals(listOf<String?>("stick"), told)
    }

    @Test
    fun goesToTheTopWhenTheStickIsGone() {
        val browser = browser("zip")
        browser.open(roots[1])
        settle()
        val folder = browser.page!!.folders[0]
        stick.deleteRecursively()
        roots = roots.take(1)
        browser.open(folder)
        settle()
        assertEquals(device, browser.page!!.folder)
        assertFalse(browser.page!!.hasUp)
        roots = emptyList()
        device.deleteRecursively()
        browser.start()
        settle()
        assertNull(browser.page!!.folder)
        assertEquals(0, browser.page!!.roots.size)
    }
}
