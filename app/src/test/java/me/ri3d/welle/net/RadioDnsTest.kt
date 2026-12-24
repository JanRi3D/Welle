package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.net.ConnectException
import java.net.SocketException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import kotlin.concurrent.thread

class RadioDnsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val day = 86_400_000L
    private var time = 1_800_000_000_000L
    private val loop = PaperLoop()
    private val web = PaperWeb()
    private val names = PaperNames()
    private var quality = Quality.MEDIUM

    private val three = dab("SWR3", 0xD3A3, 0x10EA)
    private val one = dab("SWR1", 0xD301, 0x10EA)
    private val document = "http://epg.example.de/radiodns/spi/3.1/SI.xml"

    private fun radioDns(work: Executor = Executor { it.run() }) =
        RadioDns(web, names, loop, File(folder.root, "cache"), { quality }, { time }, ::paperParser, work)

    /** What a broadcaster has to do for its stations. */
    private fun publish() {
        for (sid in listOf("d3a3", "d301")) names.aliases["0.$sid.10ea.de0.dab.radiodns.org"] = "deswr.radiodns.example.de"
        names.services["_radioepg._tcp.deswr.radiodns.example.de"] = listOf(Names.Host("epg.example.de", 80))
        web.put(document, PaperDocuments.SI)
    }

    private fun RadioDns.ask(station: Station): List<String?> {
        val answers = ArrayList<String?>()
        address(station) { answers += it }
        loop.run()
        return answers
    }

    @Test
    fun `finds the stream and the logos of a station`() {
        publish()
        val radioDns = radioDns()
        assertEquals(listOf("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1"), radioDns.ask(three))
        assertEquals("http://epg.example.de/logos/swr3_600.png", radioDns.logos(three).first().url)
        assertEquals("one document has them all", listOf(document), web.asked)
        assertEquals("http://liveradio.example.de/swr1/master.m3u8", radioDns.ask(one).single())
        assertEquals(listOf(document), web.asked)
        assertEquals(0, web.open)
    }

    @Test
    fun `answers at once what it knows`() {
        publish()
        val radioDns = radioDns()
        radioDns.ask(three)
        var answer: String? = null
        quality = Quality.LOW
        radioDns.address(three) { answer = it }
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", answer)
        assertEquals(1, names.asked.count { "_tcp" !in it })
    }

    @Test
    fun `answers everyone who asks while it looks`() {
        publish()
        val work = ArrayList<Runnable>()
        val radioDns = radioDns { work += it }
        val answers = ArrayList<String?>()
        repeat(3) { radioDns.address(three) { answers += it } }
        assertEquals(1, work.size)
        work.single().run()
        loop.run()
        assertEquals(3, answers.size)
        assertEquals(1, answers.distinct().size)
    }

    @Test
    fun `remembers over a restart`() {
        publish()
        radioDns().ask(three)
        names.isDown = true
        web.isDown = true
        time += 6 * day
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        assertEquals(1, web.asked.size)
    }

    @Test
    fun `asks again after a week and gives the old address until then`() {
        publish()
        radioDns().ask(three)
        time += 8 * day
        web.put(document, PaperDocuments.SI.replace("play.aac", "new.aac"))
        val radioDns = radioDns()
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns.ask(three).single())
        assertEquals("https://liveradio.example.de/swr3/new.aac?quelle=dab&x=1", radioDns.ask(three).single())
        assertEquals(2, web.asked.size)
    }

    @Test
    fun `keeps an old address when it cannot ask again`() {
        publish()
        radioDns().ask(three)
        time += 30 * day
        for (failure in listOf({ names.isDown = true }, { names.isDown = false; web.isDown = true })) {
            failure()
            val radioDns = radioDns()
            assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns.ask(three).single())
        }
    }

    @Test
    fun `asks again after a day whether there is something at last`() {
        assertNull(radioDns().ask(three).single())
        val asked = names.asked.size
        time += day / 2
        assertNull(radioDns().ask(three).single())
        assertEquals("nobody asks twice a day", asked, names.asked.size)
        time += day
        publish()
        // The answer of yesterday comes first, the one of today when somebody asks again.
        val radioDns = radioDns()
        radioDns.ask(three)
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns.ask(three).single())
    }

    @Test
    fun `does not take a failure for an answer`() {
        publish()
        val radioDns = radioDns()
        names.isDown = true
        assertNull(radioDns.ask(three).single())
        assertFalse(radioDns.isOnline())
        names.isDown = false
        assertTrue(radioDns.isOnline())
        web.put(document) { web.reply("".byteInputStream(), status = 503) }
        try {
            radioDns().logos(three)
            fail("There is no answer")
        } catch (e: IOException) {
            // As it should be.
        }
        web.put(document, PaperDocuments.SI)
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
    }

    @Test
    fun `does not take the login page of a network for an answer`() {
        publish()
        radioDns().logos(three)
        val page = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Hotel</title></head><body><form>Login</form></body></html>"
        web.put(document, page)
        // It was known, and stays known.
        time += 8 * day
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        web.put(document, PaperDocuments.SI)
        time += 3_600_000
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
    }

    @Test
    fun `asks again soon when a login page came instead of an answer`() {
        publish()
        web.put(document, "<html><body>Login</body></html>")
        assertNull(radioDns().ask(three).single())
        web.put(document, PaperDocuments.SI)
        time += 60_000
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
    }

    @Test
    fun `looks behind a page that a server gives for everything`() {
        publish()
        web.put(document, "<html><body>Welcome</body></html>")
        web.put(document.replace("spi/3.1/SI.xml", "epg/XSI.xml"), PaperDocuments.SI)
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
    }

    @Test
    fun `remembers that a broadcaster has a document without stations`() {
        publish()
        web.put(document, "<serviceInformation><services></services></serviceInformation>")
        assertNull(radioDns().ask(three).single())
        val asked = web.asked.size
        assertNull(radioDns().ask(three).single())
        assertEquals(asked, web.asked.size)
    }

    @Test
    fun `tries the encrypted service and the older document, too`() {
        names.aliases["0.d313.10a5.de0.dab.radiodns.org"] = "debr.radiodns.example.de"
        names.services["_radiospi._tcp.debr.radiodns.example.de"] = listOf(Names.Host("spi.example.de", 443), Names.Host("spare.example.de", 8443))
        web.put("https://spare.example.de:8443/radiodns/epg/XSI.xml", PaperDocuments.XSI)
        val station = dab("BAYERN 3", 0xD313, 0x10A5)
        assertEquals("http://streams.example.de/bayern3_2.mp3", radioDns().ask(station).single())
        assertEquals(
            listOf(
                "https://spi.example.de/radiodns/spi/3.1/SI.xml", "https://spi.example.de/radiodns/epg/XSI.xml",
                "https://spare.example.de:8443/radiodns/spi/3.1/SI.xml", "https://spare.example.de:8443/radiodns/epg/XSI.xml",
            ),
            web.asked,
        )
    }

    @Test
    fun `goes to the next host when one is gone`() {
        names.aliases["0.d3a3.10ea.de0.dab.radiodns.org"] = "deswr.radiodns.example.de"
        names.services["_radioepg._tcp.deswr.radiodns.example.de"] = listOf(Names.Host("old.example.de", 80), Names.Host("epg.example.de", 80))
        val old = "http://old.example.de/radiodns/spi/3.1/SI.xml"
        web.put(old) { throw ConnectException() }
        web.put(document, PaperDocuments.SI)
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        assertEquals("a dead host is not asked for the older document", listOf(old, old, document), web.asked)
    }

    @Test
    fun `tries once more when a connection breaks`() {
        publish()
        val half = PaperDocuments.SI.substringBefore("<shortName>SWR1").byteInputStream()
        val broken = object : InputStream() {
            override fun read() = throw SocketException("Reset")
        }
        var tries = 0
        web.put(document) { web.reply(if (++tries == 1) SequenceInputStream(half, broken) else PaperDocuments.SI.byteInputStream(), address = document) }
        assertEquals("http://liveradio.example.de/swr1/master.m3u8", radioDns().ask(one).single())
        assertEquals(2, tries)
    }

    @Test
    fun `finds a station that does not tell its country`() {
        publish()
        assertEquals("http://epg.example.de/logos/swr3_600.png", radioDns().logos(three.copy(ecc = 0)).first().url)
    }

    @Test
    fun `asks under every ensemble and for the main programme`() {
        assertEquals(
            listOf(
                "2.d3a3.10ea.de0.dab.radiodns.org", "0.d3a3.10ea.de0.dab.radiodns.org",
                "2.d3a3.10eb.de0.dab.radiodns.org", "0.d3a3.10eb.de0.dab.radiodns.org",
            ),
            Broadcasters.namesOf(dab("SWR3", 0xD3A3, 0x10EA, 0x10EB, scids = 2)),
        )
        assertEquals("4 digits each", "0.0d21.00bc.0e0.dab.radiodns.org", Broadcasters.namesOf(dab("?", 0xD21, 0xBC)).single())
    }

    @Test
    fun `lets several wait for the same document`() {
        publish()
        val isAsked = CountDownLatch(1)
        val goOn = CountDownLatch(1)
        web.put(document) {
            isAsked.countDown()
            goOn.await()
            web.reply(PaperDocuments.SI.byteInputStream(), address = document)
        }
        val radioDns = radioDns()
        val logos = ArrayList<LogoLink>()
        val workers = List(4) { thread { radioDns.logos(three).first().let { synchronized(logos) { logos += it } } } }
        isAsked.await()
        Thread.sleep(50)
        goOn.countDown()
        workers.forEach { it.join(5_000) }
        assertEquals(4, logos.size)
        assertEquals(1, web.asked.size)
    }

    @Test
    fun `is not disturbed by a clock that is not set yet`() {
        publish()
        radioDns().ask(three)
        time = 5_000
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        assertEquals(1, web.asked.size)
    }

    @Test
    fun `does not believe a document with a mistake for long`() {
        publish()
        web.put(document, PaperDocuments.SI.substringBefore("<shortName>SWR1") + "</oops>")
        assertEquals("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        assertNull(radioDns().ask(one).single())
        assertEquals(1, web.asked.size)
        web.put(document, PaperDocuments.SI)
        time += day + 60_000
        assertEquals("http://liveradio.example.de/swr1/master.m3u8", radioDns().ask(one).single())
    }

    @Test
    fun `starts over when its files are damaged`() {
        val damages = listOf("", "{\"names\":[\"de0.10ea.d3a3.0\"] ... \n\u0000\u0001")
        for ((i, damage) in damages.withIndex()) for (which in listOf({ _: File -> true }, { it.name == "names" }, { it.name != "names" })) {
            publish()
            radioDns().ask(three)
            for (file in File(folder.root, "cache").listFiles()!!.filter(which)) {
                file.writeText(damage)
                file.setLastModified(time)
            }
            assertEquals("damage $i", "https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", radioDns().ask(three).single())
        }
    }
}
