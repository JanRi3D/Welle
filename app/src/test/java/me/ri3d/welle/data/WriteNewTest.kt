package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class WriteNewTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val folder by lazy { File(temporary.root, "Documents/Welle") }

    private fun write(name: String, text: String) = writeNew(listOf(folder), name) { it.write(text.toByteArray()) }

    private fun names() = folder.list().orEmpty().sorted()

    @Test
    fun aNameThatExistsGetsANumber() {
        assertEquals("logos.zip", write("logos.zip", "one").name)
        assertEquals("logos-2.zip", write("logos.zip", "two").name)
        assertEquals("logos-3.zip", write("logos.zip", "three").name)
        assertEquals("one", File(folder, "logos.zip").readText())
        assertEquals("two", File(folder, "logos-2.zip").readText())
        assertEquals("README", write("README", "").name)
        assertEquals("README-2", write("README", "").name)
        assertEquals("a.b.json", write("a.b.json", "").name)
        assertEquals("a.b-2.json", write("a.b.json", "").name)
    }

    @Test
    fun nothingStaysOfAFileThatFailed() {
        for (error in listOf(IOException("full"), IllegalStateException("a mistake"))) {
            try {
                writeNew(listOf(folder), "a.zip") {
                    it.write(ByteArray(100_000))
                    throw error
                }
                fail()
            } catch (e: Exception) {
                assertEquals(error, e)
            }
            assertEquals(emptyList<String>(), names())
        }
    }

    @Test
    fun theFileHasItsNameOnlyWhenItIsComplete() {
        writeNew(listOf(folder), "a.zip") {
            it.write(1)
            it.flush()
            assertEquals(1, names().size)
            assertTrue(names()[0].startsWith("."))
        }
        assertEquals(listOf("a.zip"), names())
    }

    @Test
    fun aDraftOfAKilledProcessIsWrittenOver() {
        folder.mkdirs()
        File(folder, ".welle.part").writeText("half a very long file")
        write("a.zip", "new")
        assertEquals("new", File(folder, "a.zip").readText())
        assertEquals(listOf("a.zip"), names())
    }

    @Test
    fun takesTheFirstFolderThatWorks() {
        val blocked = temporary.newFile("blocked")
        val other = File(temporary.root, "other")
        var calls = 0
        val file = writeNew(listOf(File(blocked, "Welle"), folder, other), "a.zip") { calls++ }
        assertEquals(folder, file.parentFile)
        assertEquals(1, calls)
        try {
            writeNew(listOf(File(blocked, "Welle")), "a.zip") { calls++ }
            fail()
        } catch (e: IOException) {
            assertEquals(1, calls)
        }
        try {
            writeNew(emptyList(), "a.zip") {}
            fail()
        } catch (e: IOException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
}
