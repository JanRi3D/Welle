package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import me.ri3d.welle.net.FakeHttp.Question
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class HlsReceiverTest {
    private val stage = Stage()
    private val web = stage.web
    private val ears get() = stage.ears
    private val began = stage.loop.now

    @After fun close() = stage.stream.close()

    /**
     * A live station that makes a segment of [FRAMES] frames every ten seconds, the first of them number 100.
     * The marks of the frames go on from segment to segment, so that every gap and every repetition shows.
     */
    private open inner class Station(val window: Int = 6) {
        var isDown = false

        open fun numbers(ms: Long): LongRange = (100 + ms / 10_000).let { it..it + window - 1 }
        open fun pack(number: Long): ByteArray = Made.join(frames(number))
        open fun lines(number: Long) = "#EXTINF:10,\n$number.aac\n"
        open val head = ""
        open val tail = ""

        fun frames(number: Long) = List(FRAMES) { Made.aac((number - 100).toInt() * FRAMES + it) }

        fun playlist(ms: Long) = numbers(ms).let { numbers ->
            "#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:${numbers.first}\n$head" + numbers.joinToString("") { lines(it) } + tail
        }

        open fun answer(question: Question): Http.Reply {
            if (isDown) throw IOException("Nobody there")
            val name = question.url.substringBefore('?').substringAfterLast('/')
            return if (name.endsWith("m3u8")) web.reply(playlist(question.at - began), "application/vnd.apple.mpegurl", question.url)
            else file(question, pack(name.substringBefore('.').toLong()))
        }

        fun file(question: Question, bytes: ByteArray): Http.Reply {
            val range = question.headers["Range"] ?: return web.reply(bytes)
            val (from, to) = Regex("bytes=(\\d+)-(\\d*)").find(range)!!.destructured
            return web.reply(bytes.copyOfRange(from.toInt(), if (to.isEmpty()) bytes.size else minOf(bytes.size, to.toInt() + 1)), status = 206)
        }
    }

    private fun play(station: Station, seconds: Int, url: String = "https://cdn/live.m3u8") {
        web.answer = station::answer
        stage.open(url)
        stage.pass(seconds * 1000L)
    }

    private fun files() = web.urls.filter { "m3u8" !in it }.map { it.substringAfterLast('/') }

    /** Everything from one segment to another, without a gap. */
    private fun assertSegments(from: Int, to: Int) {
        val marks = ears.marks.toList()
        val seen = "${web.questions.map { "${it.at - began} ${it.url.substringAfterLast('/')}" }}"
        for ((a, b) in marks.zipWithNext()) assertEquals(seen, a + 1, b)
        assertEquals(seen, (from - 100) * FRAMES..(to - 99) * FRAMES - 1, marks.first()..marks.last())
    }

    @Test fun playsEverySegmentOnce() {
        play(Station(), 600)
        assertEquals(listOf("0 connected AAC 128 kbps"), ears.told)
        // The reserve at the start, and then one after the other.
        assertSegments(103, 165)
        assertEquals((103..165).map { "$it.aac" }, files())
        assertTrue("${web.urls.size}", web.urls.count { "m3u8" in it } < 70)
        assertEquals("gzip", web.questions.last { "m3u8" in it.url }.headers["Accept-Encoding"])
        assertEquals(0, web.open.get())
    }

    @Test fun asksForShortPlaylists() {
        val station = object : Station(window = 300) {
            override val head = "#EXT-X-SERVER-CONTROL:CAN-SKIP-UNTIL=60\n"
            override fun answer(question: Question): Http.Reply {
                if ("_HLS_skip=YES" !in question.url) return super.answer(question).also { assertTrue("m3u8" !in question.url || question.at == began) }
                assertEquals("https://cdn/live.m3u8?user=1&_HLS_skip=YES", question.url)
                val numbers = numbers(question.at - began)
                return web.reply(
                    "#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXT-X-MEDIA-SEQUENCE:${numbers.first}\n#EXT-X-SERVER-CONTROL:CAN-SKIP-UNTIL=60\n#EXT-X-SKIP:SKIPPED-SEGMENTS=293\n" +
                        (numbers.first + 293..numbers.last).joinToString("") { lines(it) },
                    address = question.url,
                )
            }
        }
        play(station, 100, "https://cdn/live.m3u8?user=1")
        assertSegments(397, 409)
        assertEquals(1, ears.told.size)
    }

    @Test fun asksForWholePlaylistsIfItMust() {
        val station = object : Station() {
            override val head = "#EXT-X-SERVER-CONTROL:CAN-SKIP-UNTIL=60\n"
            override fun answer(question: Question) = if ("_HLS_skip" in question.url) web.refusal(403) else super.answer(question)
        }
        play(station, 60)
        assertSegments(103, 111)
        assertEquals(1, web.urls.count { "_HLS_skip" in it })
        assertEquals(1, ears.told.size)
    }

    @Test fun startsWithAReserve() {
        val short = object : Station(window = 20) {
            override fun lines(number: Long) = "#EXTINF:3.0,\n$number.aac\n"
        }
        play(short, 1)
        assertSegments(113, 119)
        val few = Station(window = 2)
        stage.ears = Ears(stage.loop)
        play(few, 1)
        assertSegments(100, 101)
    }

    @Test fun goesOnInTheMiddleOfASegment() {
        for (canDoParts in listOf(true, false)) {
            stage.ears = Ears(stage.loop)
            var isCut = false
            val station = object : Station() {
                override fun answer(question: Question): Http.Reply {
                    if ("104.aac" !in question.url) return super.answer(question)
                    if (!isCut) {
                        isCut = true
                        return web.reply(FakeHttp.Feed(pack(104).copyOf(3333)).also { it.fail() })
                    }
                    assertEquals("bytes=3333-", question.headers["Range"])
                    return if (canDoParts) super.answer(question) else web.reply(pack(104))
                }
            }
            web.answer = station::answer
            stage.open("https://cdn/live.m3u8")
            stage.pass(5000)
            assertSegments(103, 105)
            assertEquals(1, ears.told.size)
        }
    }

    @Test fun keepsAShortTunnelToItself() {
        val station = Station()
        play(station, 39)
        station.isDown = true
        stage.pass(11_000)
        station.isDown = false
        stage.pass(15_000)
        assertEquals(1, ears.told.size)
        assertSegments(103, 111)
    }

    @Test fun losesNothingInATunnel() {
        val station = object : Station(window = 8) {
            override fun answer(question: Question): Http.Reply {
                // The network goes while this one is on its way.
                if ("108.aac" !in question.url || question.headers["Range"] != null) return super.answer(question)
                isDown = true
                return web.reply(FakeHttp.Feed(pack(108).copyOf(5000)).also { it.fail() })
            }
        }
        play(station, 55)
        assertEquals(listOf("0 connected AAC 128 kbps", "22000 lost"), ears.told.map { it.replace(Regex("^2\\d{4}"), "22000") })
        station.isDown = false
        stage.pass(60_000)
        assertEquals(3, ears.told.size)
        assertSegments(105, 117)
    }

    @Test fun jumpsAheadWhenItIsTooLate() {
        val station = Station()
        play(station, 20)
        station.isDown = true
        stage.pass(100_000)
        station.isDown = false
        stage.pass(40_000)
        // Everything up to 107, and then from the newest three on.
        val marks = ears.marks.toList()
        val jump = marks.zipWithNext().single { (a, b) -> b != a + 1 }
        assertEquals((108 - 100) * FRAMES - 1, jump.first)
        assertTrue(jump.second >= (112 - 100) * FRAMES && jump.second % FRAMES == 0)
        assertEquals(marks.sorted(), marks)
    }

    @Test fun doesNotCatchUpWithMoreThanAMinute() {
        val station = Station(window = 100)
        play(station, 20)
        station.isDown = true
        stage.pass(100_000)
        station.isDown = false
        stage.pass(20_000)
        val jump = ears.marks.toList().zipWithNext().single { (a, b) -> b != a + 1 }
        assertTrue("$jump", jump.second - jump.first > 6 * FRAMES)
        assertTrue(files().last() in listOf("212.aac", "213.aac"))
    }

    @Test fun ignoresOldPlaylists() {
        // Two servers take turns, and one of them is late.
        val station = object : Station() {
            var turn = 0
            override fun numbers(ms: Long) = super.numbers(if (turn++ % 2 == 0) ms else maxOf(0, ms - 25_000))
        }
        play(station, 300)
        assertEquals(1, ears.told.size)
        assertSegments(103, ears.marks.last() / FRAMES + 100)
        assertTrue(ears.marks.last() / FRAMES + 100 >= 132)
    }

    @Test fun goesOnWhenTheStationBeginsAnew() {
        val station = object : Station() {
            override fun numbers(ms: Long) = if (ms < 60_000) super.numbers(ms) else (ms - 60_000).let { it / 10_000..it / 10_000 + 5 }
            override fun pack(number: Long) = super.pack(if (number < 100) number + 100 else number)
        }
        play(station, 100)
        assertEquals(1, ears.told.size)
        assertEquals(listOf("110.aac", "3.aac", "4.aac", "5.aac", "6.aac"), files().dropWhile { it != "110.aac" }.take(5))
    }

    @Test fun waitsForAFileThatIsLate() {
        val station = object : Station() {
            override fun answer(question: Question) =
                if ("106.aac" in question.url && question.at - began < 12_000) web.refusal(404) else super.answer(question)
        }
        play(station, 60)
        assertSegments(103, 111)
        assertEquals(1, ears.told.size)
    }

    @Test fun goesOnWithoutAFileThatIsMissing() {
        val station = object : Station() {
            override fun answer(question: Question) = if ("106.aac" in question.url) web.refusal(404) else super.answer(question)
        }
        play(station, 60)
        assertEquals((103..111).filter { it != 106 }, ears.marks.map { it / FRAMES + 100 }.distinct())
        assertEquals(1, ears.told.size)
    }

    @Test fun noticesThatNothingComesAnyMore() {
        val station = object : Station() {
            override fun numbers(ms: Long) = super.numbers(minOf(ms, 30_000))
        }
        play(station, 60)
        // Two segments and a little more after the last one.
        assertEquals(2, ears.told.size)
        assertTrue(ears.told[1], ears.told[1].substringBefore(' ').toLong() in 53_000..60_000)
        stage.pass(200_000)
        assertTrue(ears.told[2].endsWith("failed"))
        assertSegments(103, 108)
    }

    @Test fun startsAnewAfterAHold() {
        play(Station(), 30)
        stage.hold(true)
        stage.pass(300_000)
        assertEquals(0, web.open.get())
        web.questions.clear()
        stage.hold(false)
        assertEquals(listOf("136.aac", "137.aac", "138.aac"), files())
        assertTrue(ears.told.none { "lost" in it })
    }

    @Test fun opensLockedSegments() {
        val key = ByteArray(16) { (it * 3).toByte() }
        val station = object : Station() {
            override val head = "#EXT-X-KEY:METHOD=AES-128,URI=\"key?user=1\"\n"
            override fun pack(number: Long): ByteArray {
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(16) { if (it == 15) number.toByte() else 0 }))
                return cipher.doFinal(super.pack(number))
            }

            override fun answer(question: Question): Http.Reply = when {
                question.url == "https://cdn/key?user=1" -> web.reply(key)
                // Broken off within a block.
                "104.aac" in question.url && question.headers["Range"] == null -> web.reply(FakeHttp.Feed(pack(104).copyOf(1003)).also { it.fail() })
                else -> super.answer(question)
            }
        }
        play(station, 60)
        assertSegments(103, 111)
        assertEquals(1, web.urls.count { "key" in it })
    }

    @Test fun waitsForAKeyThatIsLate() {
        val key = ByteArray(16) { (it * 3).toByte() }
        var isLate = true
        val station = object : Station() {
            override val head = "#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\n"
            override fun pack(number: Long): ByteArray {
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ByteArray(16) { if (it == 15) number.toByte() else 0 }))
                return cipher.doFinal(super.pack(number))
            }

            override fun answer(question: Question): Http.Reply = when {
                "key" !in question.url -> super.answer(question)
                isLate -> web.refusal(503).also { isLate = false }
                else -> web.reply(key)
            }
        }
        play(station, 60)
        assertSegments(103, 111)
        assertEquals(2, web.urls.count { "key" in it })
    }

    @Test fun takesNoKeyWithoutAnEnd() {
        var sent = 0
        val endless = object : InputStream() {
            override fun read() = 0.also { sent++ }
        }
        val station = object : Station() {
            override val head = "#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\n"
            override fun answer(question: Question) = if ("key" in question.url) Http.Reply(200, emptyMap(), endless, question.url) {} else super.answer(question)
        }
        play(station, 60)
        assertEquals(listOf("0 failed"), ears.told)
        assertTrue("$sent bytes", sent < 10_000)
    }

    @Test fun refusesWhatCannotBeOpened() {
        val station = object : Station() {
            override val head = "#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"skd://key\",KEYFORMAT=\"com.apple.streamingkeydelivery\"\n"
        }
        play(station, 60)
        assertEquals(listOf("0 failed"), ears.told)
    }

    @Test fun readsTransportStreams() {
        val station = object : Station() {
            // The last frame goes on in the next segment.
            override fun pack(number: Long): ByteArray {
                val all = Made.join((number - 1..number + 1).flatMap { if (it < 100) emptyList() else frames(it) })
                val before = if (number > 100) FRAMES * SIZE - 100 else 0
                val sound = all.copyOfRange(before, before + FRAMES * SIZE - if (number > 100) 0 else 100)
                val song = Made.tag("TIT2" to Made.utf8("Title $number"), "TPE1" to Made.utf8("Artist"))
                return Made.join(Made.pat(0x20), Made.pmt(0x20, 0x0f to 0x21, 0x15 to 0x22), Made.pes(0x22, song), Made.pes(0x21, sound))
            }
        }
        play(station, 60)
        // The first and the last frame are not complete.
        assertEquals((3 * FRAMES until 12 * FRAMES - 1).toList(), ears.marks.toList())
        assertEquals((103..111).map { "Artist - Title $it" }, ears.texts)
    }

    @Test fun readsFragmentedMp4() {
        val station = object : Station() {
            override val head = "#EXT-X-MAP:URI=\"start.mp4\"\n"
            override fun pack(number: Long) = Made.fragment(frames(number).map { it.copyOfRange(7, SIZE) })
            override fun answer(question: Question) =
                if ("start.mp4" in question.url) web.reply(Made.moov(Made.bytes(0x2b, 0x92, 0x08))) else super.answer(question)
        }
        play(station, 60)
        assertSegments(103, 111)
        assertEquals(1, web.urls.count { "start.mp4" in it })
        assertEquals("0 connected AAC+ 64 kbps", ears.told.single())
        assertEquals("format AAC 22050", ears.events[0])
    }

    @Test fun readsPartsOfOneFile() {
        val station = object : Station() {
            private val size = FRAMES * SIZE
            override val head = "#EXT-X-MAP:URI=\"all.mp4\",BYTERANGE=\"${Made.moov().size}@0\"\n"
            private val pieces = (0..30).map { n -> Made.fragment(frames(100L + n).map { it.copyOfRange(7, SIZE) }) }
            private val all = Made.join(listOf(Made.moov()) + pieces)
            override fun lines(number: Long) = "#EXTINF:10,\n#EXT-X-BYTERANGE:${pieces[0].size}@${Made.moov().size + (number - 100) * pieces[0].size}\nall.mp4\n"
            override fun answer(question: Question) = if ("all.mp4" in question.url) file(question, all) else super.answer(question)
        }
        play(station, 60)
        assertSegments(103, 111)
    }

    @Test fun readsTitles() {
        val station = object : Station() {
            override fun lines(number: Long) = when {
                number < 105 -> "#EXTINF:10,no desc\n$number.aac\n"
                number < 107 -> "#EXTINF:10,Artist - One\n$number.aac\n"
                else -> "#EXTINF:10,title=\"Two\",artist=\"Artist\"\n$number.aac\n"
            }
        }
        play(station, 60)
        assertEquals(listOf("Artist - One", "Artist - Two"), ears.texts)
    }

    @Test fun choosesAVariant() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=140800,CODECS=\"mp4a.40.2\"\nmiddle/a.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=140800,CODECS=\"mp4a.40.2\"\nhttps://other/middle/a.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=70400,CODECS=\"mp4a.40.5\"\nlow/a.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=281600\nhigh/a.m3u8\n"
        val station = object : Station() {
            override fun answer(question: Question) = if ("master" in question.url) web.reply(master, address = "https://cdn/station/master.m3u8") else super.answer(question)
        }
        web.answer = station::answer
        for ((quality, name) in listOf(Quality.LOW to "low", Quality.MEDIUM to "middle", Quality.BEST to "high")) {
            web.questions.clear()
            stage.ears = Ears(stage.loop)
            stage.open("https://station/master.m3u8", quality)
            assertEquals(listOf("https://station/master.m3u8", "https://cdn/station/$name/a.m3u8", "https://cdn/station/$name/103.aac"), web.urls.take(3))
            assertEquals(if (quality == Quality.LOW) "AAC+" else "AAC", ears.told.single().split(' ')[2])
        }

        // The other server has the same files, so everything goes on where it was.
        stage.ears = Ears(stage.loop)
        stage.open("https://station/master.m3u8", Quality.MEDIUM)
        stage.pass(15_000)
        station.isDown = true
        stage.pass(20_000)
        station.isDown = false
        web.questions.clear()
        stage.pass(20_000)
        assertTrue(web.urls.any { it.startsWith("https://other/middle/") })
        assertEquals(ears.marks.toList(), (ears.marks[0]..ears.marks.last()).toList())
    }

    @Test fun takesAnotherVariantIfOneIsMissing() {
        val master = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=140800\nmiddle/a.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=140800\nhttps://other/middle/a.m3u8\n" +
            "#EXT-X-STREAM-INF:BANDWIDTH=281600\nhigh/a.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=70400\nlow/a.m3u8\n"
        var missing = listOf("cdn/middle")
        val station = object : Station() {
            override fun answer(question: Question) = when {
                "master" in question.url -> web.reply(master, address = question.url)
                missing.any { it in question.url } -> web.refusal(404)
                else -> super.answer(question)
            }
        }
        play(station, 60, "https://cdn/master.m3u8")
        assertSegments(103, 111)
        assertTrue(web.urls.drop(2).all { it.startsWith("https://other/middle/") })

        missing = listOf("middle")
        stage.ears = Ears(stage.loop)
        play(station, 5, "https://cdn/master.m3u8")
        assertTrue(web.urls.last().startsWith("https://cdn/low/"))

        missing = listOf("a.m3u8")
        stage.ears = Ears(stage.loop)
        web.questions.clear()
        play(station, 5, "https://cdn/master.m3u8")
        assertEquals(listOf("0 failed"), ears.told)
        assertEquals(5, web.urls.size)
    }

    @Test fun endsWithTheProgramme() {
        val station = object : Station(window = 10) {
            override fun numbers(ms: Long) = super.numbers(0)
            override val tail = "#EXT-X-ENDLIST\n"
        }
        play(station, 60)
        // It is no live station, so it is played from the start.
        assertSegments(100, 109)
        stage.pass(200_000)
        assertSegments(100, 109)
        assertTrue(ears.told.last().endsWith("failed"))
    }

    @Test fun refusesOtherFiles() {
        val station = object : Station() {
            override fun pack(number: Long) = ByteArray(80_000) { (it % 251).toByte() }
        }
        play(station, 60)
        assertEquals(listOf("0 failed"), ears.told)
        stage.ears = Ears(stage.loop)
        web.answer = { web.reply("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nmaster.m3u8\n", address = "https://cdn/master.m3u8") }
        stage.open("https://cdn/master.m3u8")
        assertEquals("0 failed", ears.told.single())
    }

    private companion object {
        const val FRAMES = 40
        const val SIZE = 372
    }
}
