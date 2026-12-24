package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.FolderBrowser
import me.ri3d.welle.data.Loop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PageFilesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    /** Does everything at once. */
    private object NoLoop : Loop {
        override val now = 0L
        override fun post(action: () -> Unit) = action()
        override fun later(ms: Long, action: () -> Unit): () -> Unit = {}
    }

    private val device by lazy { place("device", "Download/a.zip", "Music/b.zip", "Music/c.zip", "Video/d.avi", isUsb = false) }
    private val stick by lazy { place("usbhost1", "logos.zip", isUsb = true) }
    private var places = emptyList<FolderBrowser.Root>()
    private val way = FilesScreenWay(FolderBrowser(listOf("zip"), { places }, NoLoop) { it() })
    private val page get() = way.page!!

    private fun place(name: String, vararg files: String, isUsb: Boolean): FolderBrowser.Root {
        for (file in files) File(temporary.root, "$name/$file").apply { parentFile!!.mkdirs() }.writeText("")
        return FolderBrowser.Root(File(temporary.root, name), isUsb)
    }

    private fun open(folder: String) = way.open(page.folders.first { it.name == folder })

    @Test
    fun beginsAtTheFolderOneComesFrom() {
        places = listOf(device, stick)
        way.refresh()
        assertEquals("the first place", 0, way.first)
        way.open(page.roots[1])
        assertEquals("behind the way up", 1, way.first)
        assertTrue(way.up())
        assertEquals("the stick", 1, way.first)
        way.open(page.roots[0])
        open("Music")
        assertEquals(1, way.first)
        assertTrue(way.up())
        assertEquals("the way up, Download, Music", 2, way.first)
        assertEquals(places, way.roots)
    }

    @Test
    fun beginsAtTheWayUpWhenThereIsNothingElse() {
        places = listOf(device)
        way.refresh()
        assertFalse(page.hasUp)
        assertEquals(0, way.first)
        open("Video")
        assertTrue(page.files.isEmpty())
        assertEquals(0, way.first)
        places = emptyList()
        device.folder.deleteRecursively()
        way.refresh()
        assertEquals("no places at all", 0, way.first)
    }

    @Test
    fun saysWhenAFolderDoesNotOpen() {
        places = listOf(device, stick)
        way.refresh()
        way.open(page.roots[1])
        assertFalse(way.isLost)
        stick.folder.deleteRecursively()
        places = listOf(device)
        way.refresh()
        assertTrue("the stick is gone", way.isLost)
        assertEquals(device.folder, page.folder)
        way.refresh()
        assertFalse("told once", way.isLost)
        open("Music")
        way.up()
        assertFalse(way.isLost)
    }

    @Test
    fun looksAgainWhereItIs() {
        places = listOf(device, stick)
        way.refresh()
        way.open(page.roots[1])
        File(stick.folder, "new.zip").writeText("")
        way.refresh()
        assertEquals(listOf("logos.zip", "new.zip"), page.files.map { it.name })
        assertTrue("still below the choice of places", page.hasUp)
        way.up()
        way.open(page.roots[0])
        open("Music")
        File(device.folder, "Music/b.zip").delete()
        way.refresh()
        assertEquals(listOf("c.zip"), page.files.map { it.name })
        assertFalse(way.isLost)
    }

    @Test
    fun noticesANewStick() {
        places = listOf(device)
        way.refresh()
        assertEquals(device.folder, page.folder)
        places = listOf(device, stick)
        way.refresh()
        assertEquals(places, page.roots)
        assertFalse(way.isLost)
    }

    @Test
    fun knowsCardsFromSticks() {
        fun titles(isUsb: Boolean, vararg paths: String) = paths.map { FolderBrowser.Root(File(it), isUsb).title }.toSet()
        assertEquals(setOf(R.string.app_this_device), titles(false, "/storage/emulated/0", "/mnt/sdcard"))
        assertEquals(setOf(R.string.files_card), titles(true, "/mnt/extsd", "/mnt/external_sd", "/storage/extSdCard", "/storage/sdcard1", "/mnt/ext_sdcard"))
        assertEquals(
            setOf(R.string.app_usb_stick),
            titles(true, "/mnt/usbhost1", "/storage/udisk", "/mnt/sda1", "/mnt/usb_storage/sda1", "/mnt/sdcard/usbStorage/sda1", "/storage/1A2B-3C4D"),
        )
    }
}
