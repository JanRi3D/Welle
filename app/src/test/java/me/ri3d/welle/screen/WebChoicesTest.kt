package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class WebChoicesTest {
    /** The entries of a list in the texts of a language. */
    private fun texts(folder: String, list: String): Array<String> {
        val file = listOf("src", "app/src").map { File("$it/main/res/$folder/strings_web.xml") }.first { it.exists() }
        val arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string-array")
        val array = (0 until arrays.length).map { arrays.item(it) }.first { it.attributes.getNamedItem("name").nodeValue == list }
        return (0 until array.childNodes.length).map { array.childNodes.item(it) }.filter { it.nodeName == "item" }.map { it.textContent }.toTypedArray()
    }

    @Test
    fun `every country and genre has a name in both languages`() {
        for (folder in listOf("values", "values-de")) {
            assertEquals(folder, WebChoices.COUNTRIES.size, texts(folder, "web_countries").toSet().size)
            assertEquals(folder, WebChoices.GENRES.size, texts(folder, "web_genres").toSet().size)
        }
        val countries = WebChoices.sorted(texts("values-de", "web_countries"), "", Locale.GERMAN).associate { it.code to it.name }
        assertEquals("Deutschland", countries["DE"])
        assertEquals("Großbritannien", countries["GB"])
        assertEquals("Kanada", countries["CA"])
    }

    @Test
    fun `countries are in the order of the alphabet, also Österreich`() {
        val names = WebChoices.sorted(texts("values-de", "web_countries"), "DE", Locale.GERMAN).map { it.name }
        assertEquals(WebChoices.COUNTRIES.size, names.size)
        assertEquals(listOf("Belgien", "Dänemark", "Deutschland"), names.take(3))
        assertEquals(listOf("Norwegen", "Österreich", "Polen"), names.subList(names.indexOf("Österreich") - 1, names.indexOf("Österreich") + 2))
    }

    @Test
    fun `the country of the listener is always there`() {
        val countries = WebChoices.sorted(texts("values", "web_countries"), "AU", Locale.ENGLISH)
        assertEquals("AU", countries.first().code)
        assertEquals("Australia", countries.first().name)
        assertTrue(countries.size == WebChoices.COUNTRIES.size + 1)
    }
}
