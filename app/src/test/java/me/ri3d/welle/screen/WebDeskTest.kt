package me.ri3d.welle.screen

import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Station
import me.ri3d.welle.net.Playlist
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.net.WebSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class WebDeskTest {
    /** A service that answers when the test says so. */
    private class Service : WebSearch {
        val asked = ArrayList<String>()
        private var answer: ((Any?) -> Unit)? = null

        override fun find(name: String, country: String, genre: String, done: (List<WebHit>?) -> Unit) = ask("$name/$country/$genre", done)
        override fun open(address: String, done: (Playlist?) -> Unit) = ask(address, done)
        override fun open(file: PickedFile, done: (Playlist?) -> Unit) = ask(file.name, done)
        override fun test(station: Station, done: (StreamInfo?) -> Unit) = ask(station.name, done)

        private fun <A> ask(what: String, done: (A) -> Unit) {
            asked += what
            @Suppress("UNCHECKED_CAST")
            answer = done as (Any?) -> Unit
        }

        override fun cancel() {
            answer = null
        }

        /** Nobody may be waiting any more after this. */
        fun answer(what: Any?) = answer!!(what).also { answer = null }

        val isWaited get() = answer != null
    }

    private val service = Service()
    private val prefs = Prefs(Prefs.Memory())
    private val desk = WebDesk(service, prefs, "DE")
    private val hits = listOf(hit("Groove Salad"), hit("Lush"))

    private fun hit(name: String) = WebHit(name, "https://ice1.somafm.com/${name.hashCode()}")

    private fun file(name: String) = object : PickedFile {
        override val name = name
        override fun open() = ByteArrayInputStream(ByteArray(0))
    }

    @Test
    fun `the first list is what is popular at home`() {
        val finding = desk.finding
        finding.shown()
        assertEquals(listOf("/DE/"), service.asked)
        assertTrue(finding.isSearching && finding.isPopular)
        service.answer(hits)
        assertFalse(finding.isSearching)
        assertEquals(hits, finding.hits)
    }

    @Test
    fun `a search goes everywhere unless a country is chosen`() {
        val finding = desk.finding
        finding.shown()
        finding.words = " Soma "
        finding.search()
        finding.country = "FR"
        finding.genre = "jazz"
        finding.search()
        finding.words = ""
        finding.search()
        assertEquals(listOf("/DE/", "Soma//", "Soma/FR/jazz", "/FR/jazz"), service.asked)
        assertFalse(finding.isPopular)
    }

    @Test
    fun `whoever leaves during a search finds it done when they come back`() {
        val finding = desk.finding
        finding.shown()
        finding.hidden()
        assertFalse(service.isWaited)
        assertTrue(finding.isSearching)
        finding.shown()
        service.answer(hits)
        finding.hidden()
        finding.shown()
        assertEquals(hits, finding.hits)
        assertEquals(2, service.asked.size)
    }

    @Test
    fun `another service is tried if the first did not answer`() {
        val finding = desk.finding
        finding.shown()
        service.answer(null)
        assertNull(finding.hits)
        finding.hidden()
        finding.shown()
        assertEquals(1, service.asked.size)
        finding.hidden()
        prefs.searchService = "https://radio.example.org"
        finding.shown()
        assertEquals(2, service.asked.size)
        service.answer(hits)
        finding.hidden()
        prefs.searchService = "https://another.example.org"
        finding.shown()
        assertEquals("the stations that were found stay", 2, service.asked.size)
    }

    @Test
    fun `the page hears when a search begins and when it ends`() {
        val finding = desk.finding
        val heard = ArrayList<Boolean>()
        finding.changes += { heard += it.isSearching }
        finding.shown()
        service.answer(hits)
        finding.first = 1
        finding.search()
        assertEquals(listOf(true, false, true), heard)
        assertEquals("a search starts at the top of the list", 0, finding.first)
        assertEquals(emptyList<WebHit>(), finding.hits)
    }

    @Test
    fun `a playlist comes from a file or from an address`() {
        val opening = desk.opening
        opening.shown()
        assertEquals(WebOpening.Origin.NONE, opening.origin)
        opening.open(file("my-stations.m3u"))
        assertTrue(opening.isLoading)
        service.answer(Playlist("my-stations.m3u", hits))
        assertEquals(hits, opening.playlist?.stations)
        opening.open("https://example.org/radio.pls")
        assertNull("the last playlist goes away at once", opening.playlist)
        service.answer(null)
        assertFalse(opening.isLoading)
        assertEquals(WebOpening.Origin.ADDRESS, opening.origin)
        assertNull(opening.playlist)
        assertEquals(listOf("my-stations.m3u", "https://example.org/radio.pls"), service.asked)
    }

    @Test
    fun `a file chosen while the page was away is read when it is back`() {
        val opening = desk.opening
        opening.shown()
        opening.hidden()
        opening.open(file("my-stations.m3u"))
        assertEquals(emptyList<String>(), service.asked)
        assertTrue(opening.isLoading)
        opening.shown()
        service.answer(Playlist("my-stations.m3u", hits))
        assertEquals(hits, opening.playlist?.stations)
    }

    @Test
    fun `one station is tested at a time`() {
        val tests = desk.tests
        val (groove, lush) = hits.map { it.station() }
        tests.shown()
        tests.test(groove)
        assertTrue(tests.isRunning(groove.id))
        tests.test(lush)
        assertFalse(tests.isRunning(groove.id) || tests.isDone(groove.id))
        val sends = StreamInfo("MP3", 128)
        service.answer(sends)
        assertFalse(tests.isRunning(lush.id))
        assertEquals(sends, tests.result(lush.id))
        tests.test(groove)
        service.answer(null)
        assertTrue(tests.isDone(groove.id))
        assertNull(tests.result(groove.id))
        assertEquals("the other result stays", sends, tests.result(lush.id))
    }
}
