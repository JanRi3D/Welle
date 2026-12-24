package me.ri3d.welle.screen

import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.data.Daytime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The lists of texts are read by the position of an enum, so each of them needs one text for every value, in every language. */
class LookTextsTest {
    private val res = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    private fun read(folder: String): Map<String, List<String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/strings_looks.xml")).documentElement
        return (0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }.associate { entry ->
            val items = entry.getElementsByTagName("item")
            entry.getAttribute("name") to if (items.length == 0) listOf(entry.textContent) else (0 until items.length).map { items.item(it).textContent }
        }
    }

    @Test
    fun `every choice has a name`() {
        for (folder in listOf("values", "values-de")) {
            val texts = read(folder)
            assertEquals(Backdrop.entries.size, texts.getValue("picture_backdrops").size)
            assertEquals(Daytime.entries.size, texts.getValue("look_times").size)
            assertEquals(Accent.entries.size, texts.getValue("look_accents").size)
        }
    }

    @Test
    fun `both languages have the same texts with the same gaps`() {
        val english = read("values")
        val german = read("values-de")
        assertEquals(english.keys, german.keys)
        val gap = Regex("%\\d\\$[sd]|%%")
        for ((name, texts) in english) {
            assertEquals(name, texts.map { text -> gap.findAll(text).map { it.value }.toList() }, german.getValue(name).map { text -> gap.findAll(text).map { it.value }.toList() })
            assertTrue(name, german.getValue(name).all(String::isNotBlank))
        }
    }
}
