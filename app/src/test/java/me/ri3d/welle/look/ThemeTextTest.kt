package me.ri3d.welle.look

import me.ri3d.welle.data.parseJson
import me.ri3d.welle.data.textOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class ThemeTextTest {
    private fun set(
        name: String = "Walnut", sky: String = "#2A2019", ground: String = "#1D1510", text: String = "#F6ECD6", muted: String = "#C2B08F",
        button: String = "#382E26", edge: String = "#4A3A2B", main: String = "#F2542D", more: String = "",
    ) = """{"name":"$name","sky":"$sky","ground":"$ground","text":"$text","muted":"$muted","button":"$button","edge":"$edge","main":"$main"$more}"""

    private fun ivory(name: String = "Ivory") = set(name, "#EADFC9", "#D9CCB4", "#1E140B", "#4F3F2A", "#DCD1BC", "#93815F", "#B3200C")

    private fun read(text: String, fileName: String = "file.json") = ThemeText.read(parseJson(text), fileName)

    private fun good(text: String, fileName: String = "file.json") = (read(text, fileName) as ThemeFile.Good).theme

    /** Gradle runs the tests in the folder of the app, others in that of the project. */
    private fun asset(name: String): File {
        val main = listOf("src/main", "app/src/main").map(::File).find { it.isDirectory }
        assumeTrue("this test needs the files of the project", main != null)
        return File(main, "assets/themes/$name")
    }

    private fun hex(colour: Int) = colourText(colour)

    @Test
    fun readsATheme() {
        val theme = good("""{"name": "Classic Dials", "day": "Ivory", "night": "Walnut", "sets": [${set()}, ${ivory()}]}""")
        assertEquals("classic-dials", theme.id)
        assertEquals("Classic Dials", theme.name)
        assertEquals(listOf("Walnut", "Ivory"), theme.sets.map { it.name })
        assertEquals(1, theme.day)
        assertEquals(0, theme.night)
        assertFalse(theme.builtIn)

        val walnut = theme.sets[0].palette
        assertEquals(
            listOf("#2A2019", "#1D1510", "#F6ECD6", "#C2B08F", "#382E26", "#4A3A2B", "#4A3A2B", "#F2542D", "#1A0500"),
            walnut.run { listOf(sky, ground, fg, muted, well, edge, line, main, ink) }.map(::hex),
        )
        assertEquals(0x6BF6ECD6, walnut.tick)
        assertEquals(0xFF2A2019.toInt(), walnut.sky)
        assertFalse(walnut.light)
        assertTrue(theme.sets[1].palette.light)
        assertEquals("#FFFFFF", hex(theme.sets[1].palette.ink))
    }

    @Test
    fun theThemesOfTheAppHaveTheColoursOfTheDesign() {
        val design = mapOf(
            "classic-dials" to listOf(
                "Walnut #2A2019 #1D1510 #F6ECD6 #C2B08F #382E26 #4A3A2B #F2542D #1A0500",
                "Racing green #1B3728 #12281D #F6ECD6 #B9BFA6 #2A4434 #2C4A39 #F2542D #1A0500",
                "Navy #1F2F47 #152235 #F6ECD6 #B0B9C6 #2E3C51 #33455F #F2542D #1A0500",
                "Ivory #EADFC9 #D9CCB4 #1E140B #4F3F2A #DCD1BC #93815F #B3200C #FFFFFF",
            ),
            "night-flight" to listOf(
                "Ion #0B1A33 #04070E #EAF6FF #8DAAC2 #0A1526 #22405E #3FD8FF #00141D",
                "Aurora #08261F #030A08 #EBFFF7 #8DB5A6 #081A15 #1F4A3D #4DF0B0 #00180F",
                "Plasma #231038 #09050F #F8EFFF #B39CC6 #170C24 #44285E #E58AFF #1D0029",
                "Dawn #D6E6F2 #F4F8FB #0A1C2B #44596B #E7F0F6 #A9C1D3 #00617E #FFFFFF",
            ),
        )
        for ((id, sets) in design) {
            val text = textOf(asset("$id.json").readBytes())
            val theme = good(text)
            assertEquals(id, theme.id)
            assertEquals(sets, theme.sets.map { set ->
                set.name + set.palette.run { listOf(sky, ground, fg, muted, well, edge, main, ink) }.joinToString("") { " " + hex(it) }
            })
            assertEquals(text.replace("\r", ""), ThemeText.write(theme))
        }
        assertEquals("Ivory" to "Walnut", good(textOf(asset("classic-dials.json").readBytes())).run { sets[day].name to sets[night].name })
        assertEquals("Ion" to "Ion", good(textOf(asset("night-flight.json").readBytes())).run { sets[day].name to sets[night].name })
    }

    @Test
    fun forgivesHowColoursAreWritten() {
        for (sky in listOf("#2a2019", "2A2019", " # 2a 20 19 ")) assertEquals("#2A2019", hex(good("""{"sets":[${set(sky = sky)}]}""").sets[0].palette.sky))
        assertEquals("#112233", colour("#123")?.let(::hex))
        assertEquals("#FFFFFF", colour("fFf")?.let(::hex))
        assertEquals(0xFF000000.toInt(), colour("000"))
        for (wrong in listOf("", "#", "#12", "#1234", "#12345678", "red", "#GGGGGG", "-12345", "##123456", "١٢٣٤٥٦")) assertNull(wrong, colour(wrong))
    }

    @Test
    fun cutsNoCharacterInHalf() {
        val long = "a".repeat(39) + "\uD83C\uDFB5\uD83C\uDFB5"
        val theme = good("""{"name": "$long", "sets": [${set()}]}""")
        assertEquals("a".repeat(39), theme.name)
        assertEquals("a".repeat(39), good("""{"sets": [${set()}]}""", "$long.json").name)
    }

    @Test
    fun ignoresWhatItDoesNotKnow() {
        val theme = good("""{"author": {"name": "Jo"}, "name": "A", "sets": [${set(more = ""","glow":"#123456","note":[1,2]""")}], "version": 7}""")
        assertEquals("a", theme.id)
        assertEquals(1, theme.sets.size)
    }

    @Test
    fun takesTheInkFromTheFileOrChoosesOne() {
        assertEquals("#FFFFFF", hex(good("""{"sets":[${set(main = "#C03010", more = ""","onMain":"#fff"""")}]}""").sets[0].palette.ink))
        for (main in 0..0xFFFFFF step 4999) assertTrue(hex(main), contrast(main, inkOn(main)) >= 4)
        assertEquals("#1A0500", hex(inkOn(0xF2542D)))
        assertEquals("#0D0D0D", hex(inkOn(0x999999)))
        assertEquals("#FFFFFF", hex(inkOn(0x000000)))
    }

    @Test
    fun refusesWhatIsHardToRead() {
        fun result(set: String) = read("""{"name":"A","sets":[${ivory()},$set]}""")
        assertTrue(result(set()) is ThemeFile.Good)
        assertSame(ThemeFile.HardToRead, result(set(text = "#6A6059")))
        assertSame(ThemeFile.HardToRead, result(set(ground = "#C0B0A0")))
        assertSame(ThemeFile.HardToRead, result(set(button = "#D0C0B0")))
        assertSame(ThemeFile.HardToRead, result(set(muted = "#4A4039")))
        assertSame(ThemeFile.HardToRead, result(set(more = ""","onMain":"#FF6A40"""")))
    }

    @Test
    fun measuresContrastLikeTheWcag() {
        assertEquals(21.0, contrast(0xFFFFFF, 0x000000), 0.01)
        assertEquals(1.0, contrast(0x123456, 0x123456), 0.01)
        assertEquals(4.54, contrast(0x767676, 0xFFFFFF), 0.01)
        assertEquals(contrast(0xB3200C, 0xFFFFFF), contrast(0xFFFFFF, 0xB3200C), 0.0)
        assertEquals(3.0, contrast(0x949494, 0xFFFFFF), 0.04)
    }

    @Test
    fun saysWhatIsNoTheme() {
        for (text in listOf(
            "", "hello", "[]", "{}", """{"name":"A"}""", """{"name":"A","sets":[]}""", """{"name":"A","sets":{}}""", """{"name":"A","sets":[1]}""",
            """{"name":"A","sets":[${set(sky = "blue")}]}""", """{"name":"A","sets":[{"name":"B","sky":"#123456"}]}""", """{"sets":[${set()},null]}""",
            """{"name":"\u00zz"}""", "[".repeat(100_000), "{\"a\":".repeat(100_000),
        )) assertSame(text.take(40), ThemeFile.NoTheme, read(text))
        assertSame(ThemeFile.NoTheme, ThemeText.read(null, "x"))
    }

    @Test
    fun findsNamesWhereSomeAreMissing() {
        val theme = good("""{"day":"nothing","sets":[${set(name = "")},${set(name = "Walnut")},${set(name = " walnut ")},${ivory(" Old\\n  ivory ")}]}""", "my theme.json")
        assertEquals("my theme", theme.name)
        assertEquals("my-theme", theme.id)
        assertEquals(listOf("1", "Walnut", "walnut 2", "Old ivory"), theme.sets.map { it.name })
        assertEquals("the light one", 3, theme.day)
        assertEquals("the first dark one", 0, theme.night)
        assertEquals(0, good("""{"name":"Light","sets":[${ivory()}]}""").night)
        assertEquals(1, good("""{"name":"A","night":"IVORY","sets":[${set()},${ivory()}]}""").night)
        assertEquals(40, good("""{"name":"${"long ".repeat(50)}","sets":[${set()}]}""").name.length + 1)
    }

    @Test
    fun takesTwelveSetsAtMost() {
        assertEquals(12, good("""{"sets":[${(1..20).joinToString(",") { set("Set $it") }}]}""").sets.size)
    }

    @Test
    fun makesIdsThatAreFileNames() {
        assertEquals("classic-dials", ThemeText.idOf("Classic Dials"))
        assertEquals("grune-strasse-7", ThemeText.idOf("  Grüne Straße / 7 "))
        assertEquals("horizon-2", ThemeText.idOf("Horizon"))
        assertEquals("horizon-2", ThemeText.idOf("horizon!"))
        assertEquals("etc-passwd", ThemeText.idOf("../../etc/passwd"))
        assertTrue(ThemeText.idOf("Рассвет").matches(Regex("theme-[0-9a-f]+")))
    }

    @Test
    fun writesWhatItReads() {
        val old = good("""{"name":"\"Quoted\" \\ Größe","day":"B/C","night":"A","sets":[${set("A", more = ""","onMain":"#000"""")},${ivory("B/C")}]}""")
        val text = ThemeText.write(old, place = 4)
        val new = good(text)
        assertEquals(old.name, new.name)
        assertEquals(old.sets.map { it.name to it.palette }, new.sets.map { it.name to it.palette })
        assertEquals(1, new.day)
        assertEquals(0, new.night)
        assertEquals(4, parseJson(text)!!.getInt("place"))
        assertTrue("onMain" in text)
        assertEquals("only where the choice would be another one", 1, Regex("onMain").findAll(text).count())
    }

    @Test
    fun readsTextAsEditorsSaveIt() {
        val text = """{"name":"Grün","sets":[${set()}]}"""
        val files = listOf(
            text.toByteArray(), "\uFEFF$text".toByteArray(),
            byteArrayOf(-1, -2) + text.toByteArray(Charsets.UTF_16LE), byteArrayOf(-2, -1) + text.toByteArray(Charsets.UTF_16BE),
        )
        for (bytes in files) assertEquals("Grün", good(textOf(bytes)).name)
        assertEquals("", textOf(ByteArray(0)))
    }
}
