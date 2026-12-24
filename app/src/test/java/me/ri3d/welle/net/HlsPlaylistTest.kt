package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.HlsPlaylist.Part
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistTest {
    private fun read(text: String) = HlsPlaylist.read(text.trimIndent().replace("\n", "\r\n"), "https://h/a/list.m3u8?t=1")

    private fun offers(vararg lines: String) = read("#EXTM3U\n" + lines.mapIndexed { i, line -> "#EXT-X-STREAM-INF:$line\n$i.m3u8" }.joinToString("\n"))
    private fun HlsPlaylist.pick(quality: Quality, turn: Int = 0) = inOrder(quality, turn)[0].url.removePrefix("https://h/a/").removeSuffix(".m3u8")

    @Test fun choosesByQuality() {
        val list = offers(
            "BANDWIDTH=140800,CODECS=\"mp4a.40.2\"", "BANDWIDTH=52800,CODECS=\"mp4a.40.5\"", "BANDWIDTH=339200,CODECS=\"mp4a.40.2\"", "BANDWIDTH=70400,CODECS=\"mp4a.40.5\"",
        )
        assertEquals("3", list.pick(Quality.LOW))
        assertEquals("0", list.pick(Quality.MEDIUM))
        assertEquals("2", list.pick(Quality.BEST))
    }

    @Test fun takesTheSmallestIfAllAreLarger() {
        val list = offers("BANDWIDTH=320000", "BANDWIDTH=192000", "BANDWIDTH=256000")
        assertEquals("1", list.pick(Quality.LOW))
        assertEquals("1", list.pick(Quality.MEDIUM))
        assertEquals("2", offers("BANDWIDTH=96000", "BANDWIDTH=900000,AVERAGE-BANDWIDTH=100000", "BANDWIDTH=150000").pick(Quality.MEDIUM))
    }

    @Test fun prefersSoundWithoutAPicture() {
        val list = offers("BANDWIDTH=900000,RESOLUTION=640x360", "BANDWIDTH=300000,CODECS=\"avc1.42e00a,mp4a.40.2\"", "BANDWIDTH=64000,CODECS=\"mp4a.40.5\"")
        for (quality in Quality.entries) assertEquals("2", list.pick(quality))
        val films = offers("BANDWIDTH=900000,RESOLUTION=640x360", "BANDWIDTH=300000,RESOLUTION=320x180")
        for (quality in Quality.entries) assertEquals("1", films.pick(quality))
    }

    @Test fun takesTheSoundtrackAlone() {
        val list = read(
            """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="low",NAME="Other, too",URI="other.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="low",NAME="Main",DEFAULT=YES,URI="../low.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="high"
            film.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=500000,RESOLUTION=320x180,AUDIO="low"
            small.m3u8
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="high",NAME="Main",URI="https://other/high.m3u8"
            #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=100,URI="no.m3u8"
            """,
        )
        assertEquals("https://h/low.m3u8", list.inOrder(Quality.LOW, 0)[0].url)
        assertEquals("https://other/high.m3u8", list.inOrder(Quality.BEST, 0)[0].url)
    }

    @Test fun goesThroughEqualServersAndLeavesOutWhatCannotPlay() {
        val list = offers("BANDWIDTH=64000,CODECS=\"ec-3\"", "BANDWIDTH=70000", "BANDWIDTH=70000", "BANDWIDTH=48000")
        assertEquals(listOf("1", "2", "1"), (0..2).map { list.pick(Quality.LOW, it) })
        assertEquals("0", offers("BANDWIDTH=64000,CODECS=\"fLaC\"").pick(Quality.BEST))
        assertTrue(read("#EXTM3U").inOrder(Quality.LOW, 0).isEmpty())
    }

    @Test fun readsSegments() {
        val list = read(
            """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:4711
            #EXT-X-DISCONTINUITY-SEQUENCE:3
            #EXTINF:5.99,Artist - Title, live
            a.ts
            #EXT-X-DISCONTINUITY
            #EXT-X-PROGRAM-DATE-TIME:2026-12-24T01:00:00.000Z
            #EXTINF:6
            /b.ts?x=1

            #EXT-X-GAP
            #EXTINF:6,
            gone.ts
            #EXTINF:4.004,
            https://other/c.ts
            """,
        )
        assertTrue(list.variants.isEmpty())
        assertFalse(list.ended)
        assertEquals(6000, list.targetMs)
        assertEquals(listOf(4711L, 4712L, 4714L), list.segments.map { it.number })
        assertEquals(listOf("https://h/a/a.ts", "https://h/b.ts?x=1", "https://other/c.ts"), list.segments.map { it.file.url })
        assertEquals(listOf(5990L, 6000L, 4004L), list.segments.map { it.ms })
        assertEquals(listOf("Artist - Title, live", "", ""), list.segments.map { it.title })
        assertEquals(listOf(false, true, false), list.segments.map { it.isCut })
    }

    @Test fun knowsWhatWasSkipped() {
        val list = read(
            """
            #EXTM3U
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:1000
            #EXT-X-SERVER-CONTROL:CAN-BLOCK-RELOAD=YES,CAN-SKIP-UNTIL=24
            #EXT-X-SKIP:SKIPPED-SEGMENTS=4567
            #EXTINF:4,
            a.ts
            #EXTINF:4,
            b.ts
            """,
        )
        assertTrue(list.canSkip)
        assertEquals(listOf(5567L, 5568L), list.segments.map { it.number })
    }

    @Test fun readsOnlyTheEndOfHours() {
        fun hours(end: String) = "\uFEFF#EXTM3U\r\n#EXT-X-TARGETDURATION:4\r\n#EXT-X-MEDIA-SEQUENCE:7\r\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\r\n" +
            (0 until 5000).joinToString("") { "#EXT-X-PROGRAM-DATE-TIME:2026-12-24T02:29:14.815+01:00\r\n#EXTINF:3.98933,\r\nsegment_$it.ts\r\n${if (it == 4900) "#EXT-X-DISCONTINUITY\r\n" else ""}" } + end
        val list = HlsPlaylist.read(hours("\r\n"), "https://h/a/list.m3u8")
        assertEquals(200, list.segments.size)
        assertEquals((4807L until 5007L).toList(), list.segments.map { it.number })
        assertEquals("https://h/a/segment_4999.ts", list.segments.last().file.url)
        assertEquals("https://h/a/key", list.segments.first().key!!.url)
        assertEquals("segment_4901.ts", list.segments.single { it.isCut }.file.name)
        assertFalse(list.canSkip)
        assertEquals(5000, HlsPlaylist.read(hours("#EXT-X-ENDLIST"), "https://h/a/list.m3u8").segments.size)
    }

    @Test fun hasAnEnd() {
        for (lines in listOf("a\n".repeat(1_000_000), "#EXT-X-STREAM-INF:BANDWIDTH=1\na\n".repeat(100_000))) {
            assertThrows(NoRadio::class.java) { HlsPlaylist.read("#EXTM3U\n#EXT-X-ENDLIST\n$lines", "https://h/") }
        }
        assertEquals(10_000, HlsPlaylist.read("#EXTM3U\n#EXT-X-ENDLIST\n" + "#EXTINF:4,\na\n".repeat(10_000), "https://h/").segments.size)
    }

    @Test fun readsKeys() {
        val list = read(
            """
            #EXTM3U
            #EXTINF:10,
            1.ts
            #EXT-X-KEY:METHOD=AES-128,URI="key?a=1,2",IV=0x0102030405060708090A0B0C0D0E0F10
            #EXTINF:10,
            2.ts
            #EXT-X-KEY:METHOD=AES-128,URI="key2"
            #EXTINF:10,
            3.ts
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://x",KEYFORMAT="com.apple.streamingkeydelivery"
            #EXTINF:10,
            4.ts
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:12,
            5.ts
            #EXT-X-ENDLIST
            """,
        )
        val (one, two, three, four, five) = list.segments
        assertNull(one.key)
        assertEquals("https://h/a/key?a=1,2", two.key!!.url)
        assertArrayEquals(ByteArray(16) { (it + 1).toByte() }, two.key.startOf(two))
        assertArrayEquals(ByteArray(16) { if (it == 15) 2 else 0 }, three.key!!.startOf(three))
        assertEquals("", four.key!!.url)
        assertNull(five.key)
        assertTrue(list.ended)
        assertEquals(12_000, list.targetMs)
    }

    private fun part(link: String, from: Long, length: Long) = Part(null, link, from, length)

    @Test fun readsPartsOfFiles() {
        val list = read(
            """
            #EXTM3U
            #EXT-X-TARGETDURATION:10
            #EXT-X-MAP:URI="all.mp4",BYTERANGE="700@0"
            #EXT-X-BYTERANGE:1000@700
            #EXTINF:10,
            all.mp4
            #EXTINF:10,
            #EXT-X-BYTERANGE:500
            all.mp4
            #EXT-X-MAP:URI="new.mp4"
            #EXTINF:10,
            other.m4s
            """,
        )
        assertEquals(listOf(part("all.mp4", 700, 1000), part("all.mp4", 1700, 500), part("other.m4s", 0, -1)), list.segments.map { it.file })
        assertEquals(listOf(part("all.mp4", 0, 700), part("all.mp4", 0, 700), part("new.mp4", 0, -1)), list.segments.map { it.start })
        assertEquals("https://h/a/new.mp4", list.segments[2].start!!.url)
    }
}
