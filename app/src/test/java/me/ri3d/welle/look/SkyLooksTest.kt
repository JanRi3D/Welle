package me.ri3d.welle.look

import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Storage
import me.ri3d.welle.data.parseJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.TimeZone

class SkyLooksTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val folder by lazy { File(temporary.root, "looks") }
    private val loop = HandLoop()
    private val prefs = Prefs(Prefs.Memory())
    private var start = utc("2026-06-20 23:00")
    private val now get() = start + loop.now

    private val device = object : Surroundings {
        override var isDark = false
        override var zone: TimeZone = TimeZone.getTimeZone("Europe/Berlin")
        var place: Position? = null
        var asked = 0
        var texts = listOf<String>()
        lateinit var changed: () -> Unit

        override fun position() = place.also { asked++ }
        override fun themes() = texts
        override fun watch(changed: () -> Unit) {
            this.changed = changed
        }
    }

    private val saved = HashMap<String, String>()
    private val storage = object : Storage {
        override val hasUsb = false
        override fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit) {
            saved["$folder/$name"] = ByteArrayOutputStream().also(write).toString("UTF-8")
            loop.post { done(name) }
        }
    }

    private fun looks() = SkyLooks(prefs, folder, storage, loop, { now }, device) { it() }

    private fun palette(sky: String, text: String) = parseJson(
        """{"name":"x","sets":[{"name":"x","sky":"$sky","ground":"$sky","text":"$text","muted":"$text","button":"$sky","edge":"$text","main":"$text"}]}""",
    ).let { (ThemeText.read(it, "x") as ThemeFile.Good).theme.sets[0].palette }

    private val white = ThemeSet("White", palette("#FFFFFF", "#101010"))
    private val black = ThemeSet("Black", palette("#000000", "#EEEEEE"))
    private val brown = ThemeSet("Dark/brown", palette("#201000", "#DDDDDD"))
    private fun theme(name: String = "Plain", day: Int = 0, night: Int = 1) = Theme(ThemeText.idOf(name), name, listOf(white, black, brown), day, night)

    private fun file(text: String, fileName: String = "a.json") = object : PickedFile {
        override val name = fileName
        override fun open() = ByteArrayInputStream(text.toByteArray())
    }

    private fun assertClose(expected: String, actual: Long) =
        assertTrue("${(actual - utc(expected)) / 60_000} minutes off", Math.abs(actual - utc(expected)) < 3 * 60_000)

    @Test
    fun aThemeFromAFileChangesWithTheSun() {
        val looks = looks()
        looks.add(theme())
        assertEquals(black.palette, looks.palette)
        assertTrue(looks.isNight)

        val told = ArrayList<Pair<Long, Palette>>()
        looks.changes += { told += now to it }
        loop.turn(48 * 3_600_000L)
        assertEquals(listOf(white.palette, black.palette, white.palette, black.palette), told.map { it.second })
        assertClose("2026-06-21 02:43", told[0].first)
        assertClose("2026-06-21 19:33", told[1].first)
        assertClose("2026-06-22 02:43", told[2].first)
    }

    @Test
    fun sleepsUntilSomethingChanges() {
        start = utc("2026-06-21 02:20")
        val looks = looks()
        looks.add(theme())
        var sunrise = 0L
        looks.changes += { sunrise = now }
        val wait = loop.next!!
        loop.turn(wait - 1)
        assertEquals(0L, sunrise)
        loop.turn(1)
        assertEquals("told in the moment it was due", now, sunrise)
        assertTrue("at most an hour, for the next look at the position", loop.next!! <= 3_600_000)
    }

    @Test
    fun horizonIsDarkForPicturesFromSunsetOnAlthoughDuskGoesOn() {
        start = utc("2026-06-21 19:25")
        val looks = looks()
        assertFalse(looks.isNight)
        var told = 0
        looks.changes += { told++ }
        loop.turn(20 * 60_000)
        assertTrue(looks.isNight)
        assertEquals(1, told)
    }

    @Test
    fun followsTheClockWhenItIsSet() {
        start = utc("1970-01-01 11:00") // Noon in Berlin on a clock nobody set.
        val looks = looks()
        assertFalse(looks.isNight)
        loop.turn(8 * 3_600_000L)
        assertTrue("after 19 o'clock", looks.isNight)
        loop.turn(12 * 3_600_000L)
        assertFalse("after 7 o'clock", looks.isNight)

        start = utc("2026-12-21 17:00") - loop.now
        assertFalse(looks.isNight)
        device.changed()
        assertTrue(looks.isNight)
        device.zone = TimeZone.getTimeZone("Australia/Sydney")
        device.changed()
        assertTrue(looks.isNight)
        start = utc("2026-12-21 20:00") - loop.now
        device.changed()
        assertFalse("the sun is up in Sydney", looks.isNight)
    }

    @Test
    fun theKnownPositionIsBetterThanTheTimeZone() {
        start = utc("2026-06-21 19:35") // Sunset in Berlin, but not in Cologne.
        val looks = looks()
        assertTrue(looks.isNight)
        assertEquals(1, device.asked)
        device.place = Position(50.94, 6.96)
        device.changed()
        assertEquals("not before an hour has passed", 1, device.asked)
        looks.configurationChanged()
        assertEquals(2, device.asked)
        assertFalse(looks.isNight)

        device.place = null
        loop.turn(3 * 3_600_000L)
        assertTrue(device.asked in 4..5)
        start -= 3 * 3_600_000L
        device.changed()
        assertFalse("still knows the last one", looks.isNight)
    }

    @Test
    fun nobodyAsksForThePositionWhileTheSunDoesNotMatter() {
        prefs.daytime = Daytime.NIGHT
        val looks = looks()
        assertTrue(looks.isNight)
        assertNull("nothing to wake up for", loop.next)
        for ((daytime, night) in listOf(Daytime.DAY to false, Daytime.DUSK to true, Daytime.DAWN to false)) {
            prefs.daytime = daytime
            assertEquals(night, looks.isNight)
        }
        assertEquals(0, device.asked)
        prefs.daytime = Daytime.SUN
        assertEquals(1, device.asked)
        prefs.daytime = Daytime.DAY
        assertNull(loop.next)
    }

    @Test
    fun followsTheNightModeOfTheDevice() {
        prefs.daytime = Daytime.DEVICE
        val looks = looks()
        looks.add(theme())
        assertEquals(white.palette, looks.palette)
        device.isDark = true
        device.changed()
        assertEquals(black.palette, looks.palette)
        assertTrue(looks.isNight)
        device.isDark = false
        looks.configurationChanged()
        assertFalse(looks.isNight)
    }

    @Test
    fun remembersTheThemeAndItsSets() {
        val looks = looks()
        assertEquals(listOf("horizon"), looks.themes.map { it.id })
        assertTrue(looks.theme.builtIn)
        prefs.daytime = Daytime.DAY
        looks.add(theme())
        looks.choose(day = 2, night = 0)
        assertEquals(brown.palette, looks.palette)
        assertEquals("plain/Dark/brown/White", prefs.theme)
        assertSame("the list has the theme with the chosen sets", looks.theme, looks.themes[1])

        val again = looks()
        assertEquals("plain", again.theme.id)
        assertEquals(2, again.theme.day)
        assertEquals(0, again.theme.night)
        assertEquals(brown.palette, again.palette)
        prefs.daytime = Daytime.NIGHT
        assertEquals(white.palette, again.palette)

        again.use(again.themes[0])
        assertEquals("horizon", prefs.theme)
        again.use(again.themes[1])
        assertEquals("another theme in between does not change the choice", 2, looks().theme.day)
    }

    @Test
    fun aThemeThatIsGoneOrDamagedGivesHorizon() {
        prefs.daytime = Daytime.DAY
        looks().add(theme())
        assertEquals("plain", looks().theme.id)
        val file = File(folder, "plain.json")
        val text = file.readText()
        file.writeText(text.take(text.length / 2))
        val looks = looks()
        assertTrue(looks.theme.builtIn)
        assertEquals(1, looks.themes.size)

        file.writeText(text)
        looks.reload()
        assertEquals("plain", looks.theme.id)
        assertEquals(white.palette, looks.palette)

        prefs.theme = "plain/Gone/Black"
        assertEquals("sets that are gone give those of the file", 0, looks.theme.day)
        prefs.theme = ""
        assertTrue(looks.theme.builtIn)

        prefs.theme = "plain"
        file.writeText(text + " ".repeat(200_000))
        assertTrue("so long a file is no theme", looks().theme.builtIn)
        file.delete()
        assertTrue(looks().theme.builtIn)
    }

    @Test
    fun keepsTheOrderInWhichThemesWereOpened() {
        val looks = looks()
        for (name in listOf("Zebra", "Apple", "Moon")) looks.add(theme(name))
        looks.add(theme("Zebra", day = 2))
        fun ids(looks: SkyLooks) = looks.themes.map { it.id }
        assertEquals(listOf("horizon", "zebra", "apple", "moon"), ids(looks))
        assertEquals(ids(looks), ids(looks()))

        looks.remove(looks.themes[2])
        assertEquals("another one was removed", "zebra", looks.theme.id)
        looks.add(theme("Apple"))
        assertEquals(listOf("horizon", "zebra", "moon", "apple"), ids(looks))
        assertEquals(ids(looks), ids(looks()))
        looks.remove(looks.theme)
        assertTrue(looks.theme.builtIn)
        assertEquals("horizon", prefs.theme)
        assertEquals(listOf("horizon", "zebra", "moon"), ids(looks()))
        looks.remove(looks.themes[0])
        assertEquals("horizon", looks.themes[0].id)
    }

    @Test
    fun aNewVersionOfTheThemeInUseShowsAtOnce() {
        prefs.daytime = Daytime.DAY
        val looks = looks()
        looks.add(theme())
        val told = ArrayList<Palette>()
        looks.changes += { told += it }
        looks.add(Theme("plain", "Plain", listOf(ThemeSet("White", brown.palette), black, brown), 0, 1))
        assertEquals(listOf(brown.palette), told)
        assertEquals(2, looks.themes.size)
    }

    @Test
    fun theAccentOnlyMattersForHorizon() {
        prefs.daytime = Daytime.DAY
        val looks = looks()
        looks.add(theme())
        var told = 0
        looks.changes += { told++ }
        prefs.accent = Accent.MINT
        prefs.volume = 50
        assertEquals(0, told)
    }

    @Test
    fun previewsShowTheDayAndTheNight() {
        val looks = looks()
        val theme = theme(day = 2, night = 1)
        for (daytime in Daytime.entries) {
            val dark = daytime == Daytime.NIGHT || daytime == Daytime.DUSK
            assertEquals(daytime.name, if (dark) black.palette else brown.palette, looks.preview(daytime, theme))
            assertEquals(daytime.name, !dark, looks.preview(daytime).light)
        }
    }

    @Test
    fun readsAFileTheListenerChose() {
        val looks = looks()
        val results = ArrayList<ThemeFile>()
        val broken = object : PickedFile {
            override val name = "x.json"
            override fun open(): InputStream = throw IOException("unplugged")
        }
        looks.read(file(ThemeText.write(theme("My Own")))) { results += it }
        looks.read(file("a picture")) { results += it }
        looks.read(file(" ".repeat(300_000) + ThemeText.write(theme()))) { results += it }
        looks.read(broken) { results += it }
        assertTrue("the answer comes on the main thread", results.isEmpty())
        loop.turn()
        assertEquals("my-own", (results[0] as ThemeFile.Good).theme.id)
        assertEquals(listOf(ThemeFile.NoTheme, ThemeFile.NoTheme, ThemeFile.NoTheme), results.drop(1))
        assertEquals("reading is not adding", 1, looks.themes.size)
    }

    @Test
    fun savesAThemeToTheDownloads() {
        val looks = looks()
        looks.add(theme("My Own", day = 2))
        var name: String? = null
        looks.save(looks.theme) { name = it }
        loop.turn()
        assertEquals("my-own.json", name)
        val again = ThemeText.read(parseJson(saved.getValue("DOWNLOAD/my-own.json")), "") as ThemeFile.Good
        assertEquals(2, again.theme.day)
        assertFalse("place" in saved.getValue("DOWNLOAD/my-own.json"))
    }

    @Test
    fun savesHorizonWithItsFourSkies() {
        val looks = looks()
        looks.save(looks.theme) {}
        val json = parseJson(saved.getValue("DOWNLOAD/horizon.json"))!!
        assertEquals("Horizon", json.getString("name"))
        assertEquals("Day", json.getString("day"))
        assertEquals("Night", json.getString("night"))
        assertEquals(listOf("Dawn", "Day", "Dusk", "Night"), json.getJSONArray("sets").run { List(length()) { getJSONObject(it).getString("name") } })
        assertEquals("a file never becomes a second built-in theme", "horizon-2", ThemeText.idOf(json.getString("name")))
    }

    @Test
    fun aFileThatPosesAsTheBuiltInThemeIsLeftOut() {
        folder.mkdirs()
        File(folder, "horizon.json").writeText(ThemeText.write(theme("Horizon")))
        assertEquals(1, looks().themes.size)
    }

    @Test
    fun theThemesOfTheAppAreThereFromTheStartUntilTheyAreRemoved() {
        device.texts = listOf(ThemeText.write(theme("One")), "damaged", ThemeText.write(theme("Two")))
        val looks = looks()
        assertEquals(listOf(Theme.HORIZON, "one", "two"), looks.themes.map { it.id })
        assertEquals("nobody chose them yet", Theme.HORIZON, looks.theme.id)
        looks.remove(looks.themes[1])
        assertEquals(listOf(Theme.HORIZON, "two"), looks().themes.map { it.id })
        looks().run { remove(themes[1]) }
        assertEquals("they do not come back", listOf(Theme.HORIZON), looks().themes.map { it.id })
    }
}
