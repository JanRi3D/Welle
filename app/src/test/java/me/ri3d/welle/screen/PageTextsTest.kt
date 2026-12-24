package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PageTextsTest {
    private val project = listOf(File("."), File("..")).first { File(it, "licenses").isDirectory }

    /** All texts in their order, also those in lists: their names, and of their words only the placeholders. */
    private fun blanks(folder: String): List<String> {
        val texts = File(project, "app/src/main/res/$folder/strings_pages.xml").readText()
        return Regex("<((?:string|string-array|plurals|item)\\b[^>]*)>([^<]*)").findAll(texts)
            .map { text -> text.groupValues[1] + Regex("%\\d\\$[sd]").findAll(text.groupValues[2]).map(MatchResult::value).sorted().joinToString("") }.toList()
    }

    @Test
    fun everyTextIsThereInBothLanguages() {
        val english = blanks("values")
        assertTrue(english.size > 50)
        assertEquals(english, blanks("values-de"))
    }

    @Test
    fun theLicencesInTheAppAreThoseOfTheProject() {
        val own = File(project, "licenses").listFiles().orEmpty().filter { it.extension == "txt" }
        assertTrue(own.isNotEmpty())
        for (file in own) assertEquals(file.name, file.readLines(), File(project, "app/src/main/assets/licenses/${file.name}").readLines())
    }

    @Test
    fun everyLicenceInTheAppCanBeOpened() {
        val files = File(project, "app/src/main/assets/licenses").list().orEmpty().toSet()
        assertEquals(files, LicencesScreen.Licence.entries.map { it.file }.toSet())
    }
}
