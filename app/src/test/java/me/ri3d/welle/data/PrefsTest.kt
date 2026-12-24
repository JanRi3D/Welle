package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    private class Notebook(val written: HashMap<String, String> = HashMap()) : Prefs.Store {
        override fun read() = HashMap(written)
        override fun write(key: String, value: String?) {
            if (value == null) written.remove(key) else written[key] = value
        }
    }

    @Test
    fun `settings start as the design shows them and are saved at once`() {
        val book = Notebook()
        val prefs = Prefs(book)
        assertEquals(PresetLayout.SIX, prefs.presetLayout)
        assertEquals(18, prefs.slots)
        prefs.presetLayout = PresetLayout.SIDE
        prefs.pages = 5
        prefs.volume = 70
        prefs.clock = false
        assertEquals(60, prefs.slots)
        assertEquals(Library.SLOTS, prefs.slots)
        val again = Prefs(book)
        assertEquals(PresetLayout.SIDE, again.presetLayout)
        assertEquals(70, again.volume)
        assertFalse(again.clock)
    }

    @Test
    fun `changes tell the name, and only when something changed`() {
        val prefs = Prefs(Notebook())
        val told = ArrayList<String>()
        prefs.changes += { told += it }
        prefs.volume = 100
        prefs.volume = 90
        prefs.volume = 90
        prefs.traffic = false
        prefs.traffic = true
        assertEquals(listOf("volume", "volume", "traffic", "traffic").drop(1), told)
    }

    @Test
    fun `what is set back to the start is no longer in the file`() {
        val book = Notebook()
        Prefs(book).apply {
            accent = Accent.MINT
            accent = Accent.AMBER
        }
        assertTrue(book.written.isEmpty())
    }

    @Test
    fun `values nobody understands count as not set`() {
        val prefs = Prefs(Notebook(hashMapOf("volume" to "loud", "accent" to "PINK", "pages" to "", "somethingNew" to "1")))
        assertEquals(100, prefs.volume)
        assertEquals(Accent.AMBER, prefs.accent)
        assertEquals(3, prefs.pages)
    }

    @Test
    fun `numbers stay where the listener could have put them`() {
        val prefs = Prefs(Notebook(hashMapOf("pages" to "0", "volume" to "-5", "seeThrough" to "300", "goBack" to "100000000", "dataFromDay" to "99", "dataLimit" to "-1")))
        assertEquals(listOf(1, 0, 100, 60, 28, 0), listOf(prefs.pages, prefs.volume, prefs.seeThrough, prefs.goBack, prefs.dataFromDay, prefs.dataLimit))
        assertEquals(6, prefs.slots)
    }

    @Test
    fun `a backup replaces everything`() {
        val old = Prefs(Notebook()).apply { volume = 60; pages = 2 }
        val new = Prefs(Notebook()).apply { traffic = false; volume = 80 }
        new.replaceAll(old.all())
        assertEquals(60, new.volume)
        assertEquals(2, new.pages)
        assertTrue(new.traffic)
    }
}
