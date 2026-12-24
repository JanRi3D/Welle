package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** Whatever comes over the network, reading it must neither throw nor hang nor fill the memory. */
class DamageTest {
    private val random = Random(7)
    private var frames = 0

    private val song = Made.tag("TPE1" to Made.utf8("Artist"), "TIT2" to Made.utf8("Title"), flags = 0x40, before = Made.bytes(0, 0, 0, 6, 1, 0))
    private val aac = List(12, Made::aac)
    private val raw = aac.map { it.copyOfRange(7, it.size) }
    private val files = listOf(
        Made.join(song, Made.join(List(12, Made::mp3)), song, Made.mp3(1), Made.mp3(2)),
        Made.join(Made.pat(0x20), Made.pmt(0x20, 0x15 to 0x22, 0x0f to 0x21), Made.pes(0x22, song), Made.pes(0x21, Made.join(aac)), Made.pes(0x21, Made.join(aac))),
        Made.join(Made.moov(), Made.fragment(raw), Made.fragment(raw)),
        Made.join(Made.moov(usualSize = raw[0].size), Made.fragment(raw, withSizes = false)),
    )

    private val texts = listOf(
        "#EXTM3U\n#EXTINF:-1,Station 128k\nhttp://radio.example:8000/live?a=1\n../other.mp3\n",
        "[playlist]\nNumberOfEntries=2\nFile1=http://radio.example/a\nTitle1=A\nLength1=-1\nFile2=/b\n",
        "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",URI=\"a/b.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.5\",AUDIO=\"a\"\n64/live.m3u8\n",
        "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:77\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\",IV=0x01fF\n#EXT-X-MAP:URI=\"i.mp4\",BYTERANGE=\"9@1\"\n" +
            "#EXTINF:6.006,Artist - Title\n#EXT-X-BYTERANGE:99@10\na.ts\n#EXTINF:6,\n#EXT-X-BYTERANGE:99\na.ts\n#EXT-X-SKIP:SKIPPED-SEGMENTS=3\nb.ts\n",
        "StreamTitle='Artist - Don't Stop';StreamUrl='text=\"Title\" song_spot=\"M\" artist=\"Artist\"';",
        "https://user:pass@radio.example:8443/a/../b;c?d=e#f",
    )

    @Test fun files() {
        for (file in files) {
            read(file)
            assertTrue(frames >= 12)
            // The beginning says how to read the rest, so no byte is left out there.
            for (at in 0 until minOf(1500, file.size)) for (edge in EDGES) read(file.clone().also { it[at] = edge })
            repeat(1000) {
                read(file.clone().also { damaged -> repeat(1 + random.nextInt(9)) { damaged[random.nextInt(file.size)] = byte() } })
            }
        }
    }

    @Test fun rubbish() = repeat(300) {
        val bytes = ByteArray(random.nextInt(4000)) { byte() }
        val start = listOf("ID3", "\u0000\u0000\u0000\u0020ftyp", "G", "").random()
        read(Made.join(start.toByteArray(), bytes))
    }

    @Test fun texts() {
        for (text in texts) repeat(1500) {
            val damaged = StringBuilder(text)
            repeat(1 + random.nextInt(4)) {
                val at = random.nextInt(damaged.length)
                when (random.nextInt(3)) {
                    0 -> damaged.setCharAt(at, SIGNS[random.nextInt(SIGNS.length)])
                    1 -> damaged.insert(at, SIGNS[random.nextInt(SIGNS.length)])
                    else -> damaged.deleteCharAt(at)
                }
            }
            read(damaged.toString())
        }
    }

    private fun byte(): Byte = if (random.nextInt(3) == 0) EDGES[random.nextInt(EDGES.size)] else random.nextInt().toByte()

    private fun read(file: ByteArray) {
        frames = 0
        val unwrapper = Unwrapper({}) { _, _ -> frames++ }
        repeat(2) {
            unwrapper.begin()
            var at = 0
            while (at < file.size) {
                val n = minOf(1 + random.nextInt(2000), file.size - at)
                unwrapper.add(file.copyOfRange(at, at + n), n)
                at += n
            }
            unwrapper.end()
        }
        unwrapper.isHopeless
    }

    private fun read(text: String) {
        Titles.ofBlock(text)
        Titles.read(text)
        PlaylistReader.read(text, "http://radio.example/list")?.forEach { Rates.of(it.name) }
        val base = Address.of(text)?.toString() ?: "https://cdn.example/live/list.m3u8"
        Address.of(base)?.resolve(text)
        HlsPlaylist.read(text, base).run {
            inOrder(Quality.MEDIUM, 1).forEach { it.url }
            assertTrue(targetMs in 1000..60_000)
            for (segment in segments) {
                segment.file.url
                segment.key?.startOf(segment)
                assertTrue(segment.ms in 0..3_600_000)
            }
        }
    }

    private companion object {
        const val SIGNS = "\n\r\t ,;:=\"'@/?#&%-+.0123456789eExX\u0000\uFEFFä√"
        val EDGES = byteArrayOf(0, 1, 0x7f, 0x80.toByte(), 0xff.toByte())
    }
}
