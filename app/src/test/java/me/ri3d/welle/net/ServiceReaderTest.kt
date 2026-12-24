package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.StreamLink.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

class ServiceReaderTest {
    private class Patient(private val parser: XmlPullParser) : XmlPullParser by parser {
        override fun next(): Int = try {
            parser.next()
        } catch (e: XmlPullParserException) {
            XmlPullParser.END_DOCUMENT
        }
    }

    private fun read(document: String, base: String = "http://epg.example.de/radiodns/spi/3.1/SI.xml") = ArrayList<ServiceInfo>().also {
        ServiceReader(paperParser(), base).read(document.toByteArray().inputStream(), it::add)
    }

    @Test
    fun `reads the stations of a broadcaster`() {
        val (three, one) = read(PaperDocuments.SI)
        assertEquals("de0.10ea.d3a3.0, de0.10eb.d3a3.0", three.names.joinToString())
        assertEquals(
            listOf(
                "http://epg.example.de/logos/swr3_600.png", "http://epg.example.de/logos/swr3_128.png",
                "http://cdn.example.de/swr3%20quer.jpg", "http://epg.example.de/logos/swr3_112.png",
            ),
            three.logos.map { it.url },
        )
        assertEquals(
            listOf(StreamLink("https://liveradio.example.de/swr3/play.aac?quelle=dab&x=1", Kind.AAC, 96), StreamLink("http://liveradio.example.de/swr3/play.mp3", Kind.MP3, 128)),
            three.streams,
        )
        assertEquals("de0.10ea.d301.0", one.names.single().toString())
        assertTrue("a logo of the station before does not stay", one.logos.isEmpty())
        assertEquals(listOf(StreamLink("http://liveradio.example.de/swr1/master.m3u8", Kind.HLS, 0)), one.streams)
    }

    @Test
    fun `reads older documents with prefixes and other names`() {
        val service = read(PaperDocuments.XSI).single()
        assertEquals("de0.10a5.d313.0", service.names.single().toString())
        assertEquals(listOf(LogoLink("http://epg.example.de/img/b3.png", 320, 320)), service.logos)
        assertEquals(listOf(StreamLink("http://streams.example.de/bayern3_2.mp3", Kind.MP3, 128)), service.streams)
    }

    @Test
    fun `leaves out what cannot be used`() {
        val service = read(
            """<serviceInformation><services><service>
                <bearer id="dab:de0.10bc.d210.0"/><bearer id="fm:de0.d210.09330"/><bearer id="dab:unknown"/><bearer/>
                <bearer id="http://a.example.de/live.opus" mimeValue="audio/ogg; codecs=opus" bitrate="96"/>
                <bearer id="http://a.example.de/live.flac" mimeValue="audio/flac"/>
                <bearer id="http://a.example.de/live" mimeValue="audio/mpeg" bitrate="viel"/>
                <mediaDescription><multimedia url="ftp://a.example.de/logo.png" width="320" height="320"/></mediaDescription>
                <mediaDescription><multimedia url="/logo.svg" width="320" height="320"/></mediaDescription>
                <mediaDescription><multimedia url="/logo" width="320" height="320" mimeValue="image/svg+xml"/></mediaDescription>
                <mediaDescription><multimedia width="320" height="320"/></mediaDescription>
            </service></services></serviceInformation>""",
        ).single()
        assertEquals("de0.10bc.d210.0", service.names.single().toString())
        assertEquals(listOf(StreamLink("http://a.example.de/live", Kind.MP3, 0)), service.streams)
        assertTrue(service.logos.isEmpty())
    }

    @Test
    fun `keeps what comes before a mistake`() {
        val services = ArrayList<ServiceInfo>()
        val broken = PaperDocuments.SI.substringBefore("<shortName>SWR1") + "<shortName>SWR1</kurz>"
        try {
            ServiceReader(paperParser(), "http://epg.example.de/").read(broken.toByteArray().inputStream(), services::add)
            fail("The mistake was not noticed")
        } catch (e: XmlPullParserException) {
            assertEquals(1, services.size)
        }
    }

    @Test
    fun `notices when the end is missing`() {
        // Android's parser takes any end for the end.
        val patient = Patient(paperParser())
        val services = ArrayList<ServiceInfo>()
        try {
            ServiceReader(patient, "http://epg.example.de/").read(PaperDocuments.SI.substringBefore("<shortName>SWR1").toByteArray().inputStream(), services::add)
            fail("Nothing was noticed")
        } catch (e: XmlPullParserException) {
            assertEquals(1, services.size)
        }
    }

    @Test
    fun `gets every station through the file`() {
        for (service in read(PaperDocuments.SI)) {
            val line = service.write()
            assertTrue('\n' !in line)
            val again = ServiceInfo.read(line)
            assertEquals(service.names, again.names)
            assertEquals(service.logos, again.logos)
            assertEquals(service.streams, again.streams)
        }
    }

    @Test
    fun `knows how sure it is about a station`() {
        val station = dab("SWR3", 0xD3A3, 0x10EA)
        fun match(name: String) = DabName.read(name)!!.match(station)
        assertEquals(3, match("DE0.10EA.D3A3.0"))
        assertEquals("another ensemble", 2, match("de0.10eb.d3a3.0"))
        assertEquals("another component", 1, match("de0.10ea.d3a3.1"))
        assertEquals("another country", 0, match("de1.10ea.d3a3.0"))
        assertEquals("another station", 0, match("de0.10ea.d3a4.0"))
        assertEquals("a station that does not tell its country", 3, DabName.read("de0.10ea.d3a3.0")!!.match(station.copy(ecc = 0)))
        for (name in listOf("", "de0", "de0.10ea.d3a3", "de0.10ea.e0d3a3f0.0", "de0.10ea.xyz1.0", "...")) assertNull(name, DabName.read(name))
    }

    @Test
    fun `takes the square logo closest to the wanted size`() {
        fun best(vararg sizes: Pair<Int, Int>) =
            sizes.map { (w, h) -> LogoLink("$w x $h", w, h) }.minWithOrNull(LogoLink.bestFirst)!!.url
        assertEquals("320 x 320", best(32 to 32, 128 to 128, 320 to 320, 600 to 600, 320 to 240))
        assertEquals("600 x 600", best(32 to 32, 128 to 128, 320 to 240, 600 to 600))
        assertEquals("128 x 128", best(32 to 32, 112 to 32, 128 to 128, 320 to 240))
        assertEquals("320 x 240", best(32 to 32, 112 to 32, 320 to 240))
        assertEquals("a small one is better than none", "112 x 32", best(32 to 32, 112 to 32))
        assertEquals("256 x 256", best(256 to 256, 1024 to 1024))
    }

    @Test
    fun `takes the stream that sounds best for the allowed data`() {
        fun choose(quality: Quality, vararg links: StreamLink) = StreamLink.choose(links.toList(), quality)?.url
        val mp3 = StreamLink("mp3", Kind.MP3, 128)
        val aac = StreamLink("aac", Kind.AAC, 96)
        val low = StreamLink("low", Kind.AAC, 48)
        val high = StreamLink("high", Kind.MP3, 256)
        val hls = StreamLink("hls", Kind.HLS, 0)
        val unknown = StreamLink("unknown", Kind.MP3, 0)
        assertEquals("low", choose(Quality.LOW, mp3, aac, low, high))
        assertEquals("aac", choose(Quality.MEDIUM, mp3, aac, low, high))
        assertEquals("high", choose(Quality.BEST, mp3, aac, low, high))
        assertEquals("one that adapts itself is allowed at any quality", "hls", choose(Quality.LOW, mp3, hls))
        assertEquals("a direct one starts faster", "mp3", choose(Quality.MEDIUM, mp3, hls))
        assertEquals("the least data if nothing fits", "mp3", choose(Quality.LOW, high, mp3))
        assertEquals("unknown", choose(Quality.MEDIUM, unknown))
        assertNull(choose(Quality.BEST))
    }

    @Test
    fun `tells streams that can be played`() {
        fun kind(mime: String, url: String = "http://a.example.de/live") = StreamLink.kindOf(mime, url)
        assertEquals(Kind.MP3, kind("audio/mpeg"))
        assertEquals(Kind.AAC, kind("audio/aacp;version=2"))
        assertEquals(Kind.HLS, kind("application/vnd.apple.mpegurl"))
        assertEquals(Kind.HLS, kind("", "http://a.example.de/live.m3u8?a=b.mp3"))
        assertEquals(Kind.MP3, kind("", "http://a.example.de/LIVE.MP3"))
        for (mime in listOf("audio/ogg", "audio/opus", "audio/flac", "video/mp4", "text/html")) assertNull(mime, kind(mime))
        assertNull(kind(""))
    }
}
