package me.ri3d.welle.net

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Quality
import me.ri3d.welle.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.EOFException
import java.io.InputStream
import java.util.concurrent.Executor

class RadioBrowserTest {
    private val loop = PaperLoop()
    private val web = PaperWeb()
    private val names = PaperNames()
    private val prefs = Prefs(Prefs.Memory())

    /** What waits for a thread. Unless [isBusy], everything is done at once. */
    private val work = ArrayList<Runnable>()
    private var isBusy = false
    private val streams = ArrayList<PaperStream>()
    private var failsAtOnce = false
    private val loaded = ArrayList<Long>()
    private val search = RadioBrowser(web, names, prefs, loop, { PaperStream().also { streams += it } }, { loaded += it }, Executor { if (isBusy) work += it else it.run() })

    /** A stream that does what the test says. */
    private inner class PaperStream : WebStream {
        lateinit var sink: Sink
        lateinit var listener: WebStream.Listener
        var url = ""
        var isClosed = false
        override var hold = false

        override fun open(url: String, quality: Quality, sink: Sink, listener: WebStream.Listener) {
            this.url = url
            this.sink = sink
            this.listener = listener
            if (failsAtOnce) listener.failed()
        }

        override fun close() {
            isClosed = true
        }
    }

    private class Answers<T> : (T?) -> Unit {
        val all = ArrayList<T?>()
        override fun invoke(answer: T?) {
            all += answer
        }
    }

    private fun doWork() {
        isBusy = false
        val waiting = work.toList()
        work.clear()
        waiting.forEach { it.run() }
        loop.run()
    }

    private val query = "https://de1.api.radio-browser.info/json/stations/search?name=SWR3&hidebroken=true&order=clickcount&reverse=true&limit=60"
    private val station = """{"name":"SWR3","url":"http://a.example.de/swr3.m3u","url_resolved":"http://a.example.de/swr3.mp3","favicon":"","codec":"MP3","bitrate":128}"""

    @Test
    fun `reads what the service finds`() {
        val hits = RadioBrowser.hits(
            """[
            {"name":"\tSWR3 \u200b ","url":"http://a.example.de/swr3.m3u","url_resolved":"http://a.example.de/swr3.mp3","favicon":"https://a.example.de/swr3.png","codec":"MP3","bitrate":128},
            {"name":"SWR3 AAC","url":"http://b.example.de/swr3.aac","url_resolved":null,"favicon":null,"codec":"AAC+"},
            {"name":"Swr3","url":"http://a.example.de/swr3b.mp3","url_resolved":"","codec":"MP3"},
            {"name":"Anders","url":"https://a.example.de/swr3.mp3","url_resolved":"https://a.example.de/swr3.mp3","codec":"MP3"},
            {"name":"Ogg","url":"http://c.example.de/live.ogg","codec":"OGG"},
            {"name":"Flac","url":"http://c.example.de/live.flac","codec":"FLAC"},
            {"name":"Fernsehen","url":"http://c.example.de/tv.m3u8","codec":"AAC,H.264","hls":1},
            {"name":"","url":"http://d.example.de:8000/;","codec":"UNKNOWN"},
            {"name":"Ohne Adresse","codec":"MP3"},
            {"name":"Mikrofon","url":"rtmp://e.example.de/live","codec":"MP3"},
            42]""",
        )
        assertEquals(
            listOf(
                WebHit("SWR3", "http://a.example.de/swr3.mp3", "https://a.example.de/swr3.png"),
                WebHit("SWR3 AAC", "http://b.example.de/swr3.aac"),
                WebHit("d.example.de", "http://d.example.de:8000/;"),
            ),
            hits,
        )
    }

    @Test
    fun `makes names readable`() {
        assertEquals("Radio Köln 107,1", RadioBrowser.tidy("  Radio\u00a0\u00a0Ko\u0308ln\r\n107,1\u0000"))
        assertEquals("CLASSIC ROCK 109", RadioBrowser.tidy("\uD83C\uDFB8 \uD835\uDDD6\uD835\uDDDF\uD835\uDDD4\uD835\uDDE6\uD835\uDDE6\uD835\uDDDC\uD835\uDDD6 ROCK 109"))
        assertEquals("Радио Рекорд", RadioBrowser.tidy("Радио\u200e Рекорд"))
        assertEquals("", RadioBrowser.tidy("\uD83D\uDCFB\u200d "))
        assertEquals("♥ Schlager", RadioBrowser.tidy("♥\uFE0F Schlager"))
    }

    @Test
    fun `leaves out the search words behind a name`() {
        val words = " Jazz, Piano, Lounge, Smooth, Chill, Relax, Soft, Acoustic, Instrumental, Evening"
        assertEquals("0R - PIANO JAZZ LOUNGE", RadioBrowser.tidy("0R - PIANO JAZZ LOUNGE ||$words"))
        assertEquals("Radio X", RadioBrowser.tidy("Radio X - Das$words"))
        assertEquals("Das Radio mit dem längsten Namen in ganz Deutschland und", RadioBrowser.tidy("Das Radio mit dem längsten Namen in ganz Deutschland und Österreich"))
        assertEquals(60, RadioBrowser.tidy("x".repeat(200)).length)
        val long = "Radio Schwarzwald - Die besten Hits, die schönsten Lieder"
        assertEquals("what is not too long stays as it is", long, RadioBrowser.tidy(long))
    }

    @Test
    fun `finds the service however its address was typed`() {
        for (typed in listOf("https://de1.api.radio-browser.info", " de1.api.radio-browser.info/ ", "https://de1.api.radio-browser.info///")) {
            prefs.searchService = typed
            web.asked.clear()
            search.find(" SWR3 ", "", "", Answers())
            assertEquals(listOf(query), web.asked)
        }
        prefs.searchService = "http://192.168.1.5:8080/radio/"
        web.asked.clear()
        search.find("Björk & Co+", "DE", "hip hop", Answers())
        assertEquals(
            "http://192.168.1.5:8080/radio/json/stations/search?name=Bj%C3%B6rk%20%26%20Co%2B&countrycode=DE&tag=hip%20hop" +
                "&hidebroken=true&order=clickcount&reverse=true&limit=60",
            web.asked.single(),
        )
    }

    @Test
    fun `answers with what it found, also when that is nothing`() {
        val answers = Answers<List<WebHit>>()
        web.put(query, "[$station]")
        search.find("SWR3", "", "", answers)
        assertTrue("not before the main thread has time", answers.all.isEmpty())
        loop.run()
        assertEquals("http://a.example.de/swr3.mp3", answers.all.single()!!.single().url)
        web.put(query, "[]")
        search.find("SWR3", "", "", answers)
        loop.run()
        assertEquals(emptyList<WebHit>(), answers.all.last())
        assertEquals("every connection is closed", 0, web.open)
    }

    @Test
    fun `says so when the service cannot be reached`() {
        val answers = Answers<List<WebHit>>()
        fun ask() {
            search.find("SWR3", "", "", answers)
            loop.run()
        }
        ask()
        web.put(query, "<html>Bitte melde dich an</html>")
        ask()
        web.put(query, "[$station]".toByteArray(), status = 502)
        ask()
        web.isDown = true
        ask()
        prefs.searchService = ""
        ask()
        prefs.searchService = "ganz falsch"
        ask()
        assertEquals(List(6) { null }, answers.all)
    }

    @Test
    fun `asks once more when the connection breaks`() {
        val answers = Answers<List<WebHit>>()
        fun ask(breaks: Int) {
            var tries = 0
            val broken = object : InputStream() {
                override fun read() = throw EOFException("Broken")
            }
            web.put(query) { web.reply(if (tries++ < breaks) broken else "[$station]".byteInputStream()) }
            search.find("SWR3", "", "", answers)
            loop.run()
        }
        ask(breaks = 1)
        assertEquals("SWR3", answers.all.single()!!.single().name)
        ask(breaks = 2)
        assertNull(answers.all.last())
        assertEquals(List(4) { query }, web.asked)
        assertEquals("every connection is closed", 0, web.open)
    }

    @Test
    fun `asks another server of the project when the usual one is down`() {
        val answers = Answers<List<WebHit>>()
        fun ask() {
            web.asked.clear()
            search.find("SWR3", "", "", answers)
            loop.run()
        }
        web.put(query, "Bad Gateway".toByteArray(), status = 502)
        names.services["_api._tcp.radio-browser.info"] = listOf(Names.Host("de1.api.radio-browser.info", 443), Names.Host("fi1.api.radio-browser.info", 443))
        val other = query.replace("https://de1.api.radio-browser.info", "https://fi1.api.radio-browser.info:443")
        web.put(other, "[$station]")
        ask()
        assertEquals("SWR3", answers.all.last()!!.single().name)
        assertEquals(listOf(query, other), web.asked)

        // Nobody tells which others there are.
        names.isDown = true
        ask()
        assertNull(answers.all.last())
        assertEquals(listOf(query, query), web.asked)
        names.isDown = false

        // The listener has a server of their own.
        prefs.searchService = "https://search.example.de"
        ask()
        assertEquals("what is not there will not be there", 1, web.asked.size)
        web.put(query.replace("de1.api.radio-browser.info", "search.example.de"), "Bad Gateway".toByteArray(), status = 502)
        ask()
        assertEquals(List(2) { query.replace("de1.api.radio-browser.info", "search.example.de") }, web.asked)
        assertEquals("every connection is closed", 0, web.open)
    }

    @Test
    fun `is not brought down by a hostile answer`() {
        val answers = Answers<List<WebHit>>()
        for (text in listOf("[".repeat(100_000), "[{\"name\":\"\\uzzzz\"}]", "{}", "[]]", "")) {
            web.put(query, text)
            search.find("SWR3", "", "", answers)
            loop.run()
        }
        assertEquals(List(4) { null }, answers.all.filter { it == null }.take(4))
        assertEquals(5, answers.all.size)
    }

    @Test
    fun `reads long playlists up to a whole line`() {
        val line = "http://a.example.de/station-%05d\n"
        val text = "#EXTM3U\n" + (0 until 40_000).joinToString("") { line.format(it) }
        web.put("http://a.example.de/all.m3u", text)
        val hits = open("http://a.example.de/all.m3u")!!.stations
        assertEquals((1_000_000 - 8) / 34, hits.size)
        assertEquals("http://a.example.de/station-%05d".format(hits.size - 1), hits.last().url)
    }

    @Test
    fun `does not wait forever`() {
        val answers = Answers<List<WebHit>>()
        web.put(query, "[$station]")
        isBusy = true
        search.find("SWR3", "", "", answers)
        loop.pass(19_000)
        assertTrue(answers.all.isEmpty())
        loop.pass(2_000)
        assertEquals(listOf(null), answers.all)
        doWork()
        assertEquals("the late answer is not wanted any more", 1, answers.all.size)
        assertEquals(0, web.open)
    }

    @Test
    fun `is silent about what was asked before`() {
        val first = Answers<List<WebHit>>()
        val second = Answers<List<WebHit>>()
        web.put(query, "[$station]")
        isBusy = true
        search.find("SWR3", "", "", first)
        search.find("SWR3", "", "", second)
        doWork()
        loop.pass(60_000)
        assertTrue(first.all.isEmpty())
        assertEquals(1, second.all.size)
        search.find("SWR3", "", "", first)
        search.cancel()
        loop.pass(60_000)
        assertTrue(first.all.isEmpty())
        assertEquals(0, web.open)
    }

    @Test
    fun `can ask the next question in the answer`() {
        val second = Answers<List<WebHit>>()
        web.put(query, "[$station]")
        search.find("SWR3", "", "") { search.find("SWR3", "", "", second) }
        loop.run()
        assertEquals(1, second.all.size)
    }

    private fun open(address: String): Playlist? {
        val answers = Answers<Playlist>()
        search.open(address, answers)
        loop.run()
        return answers.all.single()
    }

    @Test
    fun `opens playlists from the web`() {
        web.put(
            "http://a.example.de/listen/Meine%20Sender.m3u?v=2",
            "#EXTM3U\r\n#EXTINF:-1,Süd\r\n/sued.mp3\r\n#EXTINF:-1,\r\nhttp://b.example.de/nord\r\nhttp://b.example.de/nord\r\n".toByteArray(Charsets.ISO_8859_1),
            address = "http://c.example.de/listen/x",
        )
        val playlist = open(" http://a.example.de/listen/Meine%20Sender.m3u?v=2 ")!!
        assertEquals("Meine Sender.m3u", playlist.name)
        assertEquals(listOf(WebHit("Süd", "http://c.example.de/sued.mp3"), WebHit("b.example.de", "http://b.example.de/nord")), playlist.stations)
        assertEquals(0, web.open)
    }

    @Test
    fun `takes a stream for a playlist with one station`() {
        val sound = ByteArray(40_000) { (it * 7).toByte() }
        sound[0] = -1
        sound[1] = 0xFB.toByte()
        val name = mapOf("icy-name" to " Mein  Sender ")
        web.put("http://a.example.de:8000/live", sound, "audio/mpeg", headers = name, address = "http://server17.example.de/live?token=1")
        assertEquals(Playlist("live", listOf(WebHit("Mein Sender", "http://a.example.de:8000/live"))), open("http://a.example.de:8000/live"))
        web.put("http://a.example.de/", sound)
        assertEquals(Playlist("a.example.de", listOf(WebHit("a.example.de", "http://a.example.de/"))), open("http://a.example.de"))
        web.put("http://a.example.de/hls.m3u8", "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=128000\n128.m3u8\n")
        assertEquals("http://a.example.de/hls.m3u8", open("http://a.example.de/hls.m3u8")!!.stations.single().url)
        web.put("http://a.example.de/ogg", "OggS".toByteArray() + ByteArray(1000), "application/ogg")
        assertNull(open("http://a.example.de/ogg"))
        web.put("http://a.example.de/seite", "<html><a href='http://a.example.de/live'>Hier</a></html>")
        assertNull(open("http://a.example.de/seite"))
        web.put("http://a.example.de/leer", "")
        assertNull(open("http://a.example.de/leer"))
        assertNull(open("http://a.example.de/weg"))
        assertNull(open("keine Adresse"))
        assertEquals(0, web.open)
    }

    @Test
    fun `opens playlists from files`() {
        fun open(content: () -> InputStream): Playlist? {
            val answers = Answers<Playlist>()
            search.open(object : PickedFile {
                override val name = "meine.pls"
                override fun open() = content()
            }, answers)
            loop.run()
            return answers.all.single()
        }
        val text = "[playlist]\nFile1=http://a.example.de/live\nTitle1=Köln\nNumberOfEntries=1\n"
        for (charset in listOf(Charsets.UTF_8, Charsets.ISO_8859_1)) {
            assertEquals(Playlist("meine.pls", listOf(WebHit("Köln", "http://a.example.de/live"))), open { text.toByteArray(charset).inputStream() })
        }
        assertNull(open { "Ein Brief an Oma".byteInputStream() })
        assertNull(open { throw SecurityException("Not allowed any more") })
    }

    @Test
    fun `believes in a station when it hears it`() {
        val answers = Answers<StreamInfo>()
        search.test(Station.web("Test", "http://a.example.de/live"), answers)
        val stream = streams.single()
        assertEquals("http://a.example.de/live", stream.url)
        stream.listener.connected(StreamInfo("MP3", 128))
        repeat(9) { stream.sink.frame(ByteArray(10)) }
        loop.run()
        assertTrue("nine frames can be an accident", answers.all.isEmpty())
        repeat(20) { stream.sink.frame(ByteArray(10)) }
        assertTrue(answers.all.isEmpty())
        loop.run()
        assertEquals(listOf(StreamInfo("MP3", 128)), answers.all)
        assertTrue(stream.isClosed)
        loop.pass(60_000)
        assertEquals(1, answers.all.size)
    }

    @Test
    fun `waits for the word of the stream even if it sounds already`() {
        val answers = Answers<StreamInfo>()
        search.test(Station.web("Test", "http://a.example.de/live"), answers)
        repeat(20) { streams.single().sink.frame(ByteArray(10)) }
        loop.run()
        assertTrue(answers.all.isEmpty())
        streams.single().listener.connected(StreamInfo("AAC", 64))
        assertEquals(listOf(StreamInfo("AAC", 64)), answers.all)
    }

    @Test
    fun `gives up on a station that sends nothing`() {
        val answers = Answers<StreamInfo>()
        search.test(Station.web("Test", "http://a.example.de/live"), answers)
        streams.last().listener.connected(StreamInfo("MP3", 128))
        loop.pass(10_000)
        assertEquals(listOf(null), answers.all)
        assertTrue(streams.last().isClosed)
        search.test(Station.web("Test", "http://a.example.de/live"), answers)
        streams.last().listener.failed()
        assertEquals(listOf(null, null), answers.all)
        failsAtOnce = true
        search.test(Station.web("Test", "http://a.example.de/live"), answers)
        assertEquals(listOf(null, null, null), answers.all)
        assertTrue(streams.all { it.isClosed })
    }

    @Test
    fun `lets go of a station when something else is asked`() {
        val tested = Answers<StreamInfo>()
        search.test(Station.web("Test", "http://a.example.de/live"), tested)
        assertFalse(streams.single().isClosed)
        search.find("SWR3", "", "", Answers())
        assertTrue(streams.single().isClosed)
        streams.single().listener.connected(StreamInfo("MP3", 128))
        repeat(20) { streams.single().sink.frame(ByteArray(10)) }
        loop.pass(60_000)
        assertTrue(tested.all.isEmpty())
    }
}
