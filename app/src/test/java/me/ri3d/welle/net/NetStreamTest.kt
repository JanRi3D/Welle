package me.ri3d.welle.net

import me.ri3d.welle.data.Quality
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class NetStreamTest {
    private val stage = Stage()
    private val web = stage.web
    private val ears get() = stage.ears

    private fun sound(from: Int, count: Int) = Made.join((from until from + count).map(Made::mp3))
    private fun answerWith(vararg first: ByteArray, type: String = "audio/mpeg", headers: Map<String, String> = emptyMap()) {
        web.answer = { web.reply(FakeHttp.Feed(*first), type, headers = headers) }
    }

    private fun assertMarks(count: Int) = assertEquals((0 until count).toList(), ears.marks.toList())

    @After fun close() = stage.stream.close()

    @Test fun playsAStation() {
        answerWith(sound(0, 10))
        stage.open("http://station/live")
        assertEquals("1", web.questions[0].headers["Icy-MetaData"])
        assertMarks(9)
        assertEquals(listOf("format MP3 44100"), ears.events)
        stage.send(sound(10, 20))
        assertEquals(listOf("format MP3 44100", "0 connected MP3 128 kbps"), ears.events)
        for (i in 30 until 100) stage.send(Made.mp3(i))
        assertMarks(99)
        assertEquals(2, ears.events.size)
        stage.stream.close()
        assertEquals(0, web.open.get())
    }

    @Test fun readsTheTexts() {
        val text = "StreamTitle='Björk - Jóga';".toByteArray(Charsets.ISO_8859_1).copyOf(32)
        val sound = sound(0, 60)
        val stream = Made.join((0 until sound.size / 1000).flatMap { i ->
            listOf(sound.copyOfRange(i * 1000, i * 1000 + 1000), if (i in 3..4) Made.bytes(2) + text else Made.bytes(0))
        })
        answerWith(stream, type = "audio/aac", headers = mapOf("icy-metaint" to "1000", "icy-br" to "128"))
        stage.open("http://station/live")
        assertMarks(59)
        assertEquals(listOf("format MP3 44100", "text Björk - Jóga", "0 connected MP3 128 kbps"), ears.events)
    }

    @Test fun triesThreeTimesAtFirst() {
        stage.open("http://station/live")
        web.answer = { throw java.security.InvalidKeyException("Not even an IOException") }
        stage.pass(60_000)
        assertEquals(listOf(0L, 1000L, 3000L), stage.times)
        assertEquals(listOf("3000 failed"), ears.told)
    }

    @Test fun givesUpAtOnceWhereNothingIs() {
        for (status in listOf(403, 404, 410)) {
            web.answer = { web.refusal(status) }
            stage.open("http://station/live")
            assertEquals("0 failed", ears.told.single())
            assertEquals(0, web.open.get())
            ears.events.clear()
        }
        web.answer = { web.refusal(503) }
        stage.open("http://station/live")
        stage.pass(30_000)
        assertEquals("3000 failed", ears.told.single())
    }

    @Test fun givesUpAtOnceWhereNoRadioIs() {
        val pages = listOf(
            web.reply("<!DOCTYPE html><html>...</html>", "text/html"), web.reply("Hello", "text/plain"),
            web.reply("OggS".toByteArray() + ByteArray(3000), "application/ogg"), web.reply("fLaC".toByteArray() + ByteArray(3000), "audio/mpeg"),
            web.reply(ByteArray(200_000) { (it % 251).toByte() }, "audio/mpeg"), web.reply("#EXTM3U\n", "audio/x-mpegurl"),
        )
        for (page in pages) {
            web.answer = { page }
            stage.open("http://station/live")
            assertEquals("0 failed", ears.told.single())
            ears.events.clear()
        }
        assertEquals(0, web.open.get())
    }

    @Test fun waitsForANetworkAtFirst() {
        stage.networks = emptySet()
        stage.open("http://station/live")
        stage.pass(7500)
        assertEquals((0..7).map { it * 1000L }, stage.times)
        stage.networks = setOf("10.0.0.7")
        answerWith(sound(0, 30))
        stage.pass(600)
        assertEquals(listOf("8000 connected MP3 128 kbps"), ears.told)
    }

    @Test fun doesNotWaitForeverForANetworkAtFirst() {
        stage.networks = emptySet()
        stage.open("http://station/live")
        stage.pass(100_000)
        assertEquals(listOf("20000 failed"), ears.told)
    }

    @Test fun givesUpWhenASilentServerStaysSilent() {
        answerWith()
        stage.open("http://station/live")
        stage.pass(100_000)
        assertEquals(listOf("20000 failed"), ears.told)
        assertEquals(0, web.open.get())
    }

    @Test fun triesForTwoMinutesOnceItWasHeard() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        stage.pass(12_000)
        web.answer = { throw IOException("Nobody there") }
        web.feed!!.end()
        stage.settle()
        assertEquals(listOf("0 connected MP3 128 kbps", "12000 lost"), ears.told)
        stage.pass(200_000)
        assertEquals(listOf(0L, 13_000L, 15_000L, 19_000L, 27_000L, 42_000L, 57_000L, 72_000L, 87_000L, 102_000L, 117_000L, 132_000L), stage.times)
        assertEquals(listOf("0 connected MP3 128 kbps", "12000 lost", "132000 failed"), ears.told)
    }

    @Test fun comesBack() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        stage.pass(5000)
        web.answer = { web.refusal(404) } // As long as the station does not reach its own server.
        web.feed!!.fail()
        stage.settle()
        stage.pass(4000)
        assertEquals(listOf(0L, 6000L, 8000L), stage.times)
        answerWith(sound(40, 40))
        stage.pass(4000)
        assertEquals(listOf("0 connected MP3 128 kbps", "5000 lost", "12000 connected MP3 128 kbps"), ears.told)
        assertEquals(1, ears.events.count { it.startsWith("format") })
        assertEquals((0 until 79).filter { it != 39 }, ears.marks.toList())

        // It broke too soon to be good, so the pauses go on growing. After a good time they are short again.
        web.feed!!.end()
        stage.settle()
        stage.pass(8000)
        assertEquals(20_000L, stage.times.last())
        stage.pass(12_000)
        web.feed!!.end()
        stage.settle()
        stage.pass(1000)
        assertEquals(34_000L, stage.times.last())
    }

    @Test fun leavesAServerThatFallsSilent() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        stage.pass(30_000)
        assertEquals(listOf("0 connected MP3 128 kbps", "13000 lost"), ears.told.take(2))
        assertEquals(14_000L, stage.times[1])
        assertEquals(1, web.open.get())
    }

    @Test fun usesANetworkThatComesBack() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        stage.pass(20_000)
        web.answer = { throw IOException("Nobody there") }
        stage.networks = emptySet()
        web.feed!!.end()
        stage.settle()
        stage.pass(50_000)
        val tries = stage.times.size
        stage.networks = setOf("10.0.0.2")
        answerWith(sound(0, 40))
        stage.pass(1000)
        assertEquals(tries + 1, stage.times.size)
        assertTrue(ears.told.last().endsWith("connected MP3 128 kbps"))
    }

    @Test fun staysOnHold() {
        answerWith(sound(0, 40), headers = mapOf("icy-metaint" to "100000"))
        stage.open("http://station/live")
        stage.pass(5000)
        stage.hold(true)
        assertEquals(0, web.open.get())
        stage.pass(100_000)
        assertEquals(1, web.questions.size)
        assertEquals(listOf("0 connected MP3 128 kbps"), ears.told)

        answerWith(sound(39, 40))
        stage.hold(false)
        assertFalse(stage.stream.hold)
        assertEquals(listOf("0 connected MP3 128 kbps", "105000 connected MP3 128 kbps"), ears.told)
        assertMarks(78)
        assertEquals(1, ears.events.count { it.startsWith("format") })
    }

    @Test fun isPatientAfterAHold() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        stage.hold(true)
        web.answer = { web.refusal(404) }
        stage.hold(false)
        stage.pass(200_000)
        assertEquals(listOf("0 connected MP3 128 kbps", "0 lost", "120000 failed"), ears.told)
    }

    @Test fun saysNothingAfterItIsClosed() {
        answerWith(sound(0, 40))
        stage.open("http://station/live")
        val feed = web.feed!!
        val before = ears.events.toList()
        stage.stream.close()
        feed.send(sound(40, 40))
        assertEquals(0, web.open.get())
        stage.loop.forgetRests()
        repeat(100) { while (stage.loop.step(stage.loop.now + 1000)) Unit }
        assertEquals(before, ears.events)
        assertMarks(39)
        assertFalse(stage.stream.hold)
    }

    @Test fun countsWhatCame() {
        web.answer = { q -> if (q.url.endsWith("m3u")) web.reply("http://station/live\n") else web.reply(FakeHttp.Feed(sound(0, 40)), "audio/mpeg") }
        stage.open("http://station/list.m3u")
        assertEquals(0, ears.bytes)
        stage.pass(1000)
        val heads = 2 * ("content-type".length + 4) + "audio/mpeg".length
        assertEquals(20L + 40 * 417 + heads, ears.bytes)
        stage.send(ByteArray(1000))
        stage.hold(true)
        stage.pass(5000)
        assertEquals(1020L + 40 * 417 + heads, ears.bytes)
    }

    @Test fun followsPlaylists() {
        val list = "[playlist]\r\nFile1=http://one/live\r\nTitle1=Station (#1 - 128k)\r\nFile2=http://two/live\r\nTitle2=Station (#2 - 128k)\r\nFile3=http://three/live\r\n"
        web.answer = { q ->
            when (q.url) {
                "http://station/list" -> web.reply(list, "audio/mpeg")
                "http://two/live" -> web.reply(FakeHttp.Feed(sound(0, 40)), "audio/mpeg")
                else -> web.refusal(404)
            }
        }
        stage.open("http://station/list")
        assertEquals(listOf("http://station/list", "http://one/live", "http://two/live"), web.urls)
        assertEquals(listOf("0 connected MP3 128 kbps"), ears.told)

        // The next try begins with the next server.
        web.feed!!.end()
        stage.settle()
        stage.pass(1000)
        assertEquals(listOf("http://station/list", "http://two/live"), web.urls.drop(3))
        web.questions.clear()

        web.answer = { web.refusal(410).takeIf { _ -> web.urls.size > 1 } ?: web.reply(list) }
        stage.open("http://station/list")
        assertEquals(4, web.urls.size)
        assertEquals("1000 failed", ears.told.last())
    }

    @Test fun choosesFromAPlaylist() {
        val list = "#EXTM3U\n#EXTINF:-1,High\nlive-256.aac\n#EXTINF:-1,Low\nlive-48.aac\n#EXTINF:-1,Middle\nlive-128.mp3\n"
        for ((quality, name) in listOf(Quality.LOW to "live-48.aac", Quality.MEDIUM to "live-128.mp3", Quality.BEST to "live-256.aac")) {
            web.questions.clear()
            web.answer = { q -> if (q.url.endsWith("m3u")) web.reply(list, address = "http://cdn/radio/list.m3u") else web.reply(FakeHttp.Feed(), "audio/mpeg") }
            stage.open("http://station/list.m3u", quality)
            assertEquals("http://cdn/radio/$name", web.urls[1])
        }
    }

    @Test fun doesNotGoRoundInCircles() {
        web.answer = { web.reply("http://station/list\n") }
        stage.open("http://station/list")
        assertEquals("0 failed", ears.told.single())
        assertTrue(web.urls.size < 10)
    }

    @Test fun leavesAMazeOfPlaylists() {
        var number = 0
        web.answer = { web.reply((1..5).joinToString("\n") { "http://station/${number++}" }) }
        stage.open("http://station/list")
        assertEquals("0 failed", ears.told.single())
        assertEquals(25, web.urls.size)
    }

    @Test fun measuresAac() {
        val frames = (0 until 150).map { Made.aac(it, if (it % 2 == 0) 360 else 400) }
        answerWith(Made.join(frames), type = "audio/aacp")
        stage.open("http://station/live")
        assertEquals(listOf("0 connected AAC 128 kbps"), ears.told)
        ears.events.clear()

        answerWith(Made.join((0 until 30).map { Made.aac(it, 300 + it, rate = 7) }), type = "audio/aacp", headers = mapOf("ice-audio-info" to "ice-samplerate=44100;ice-bitrate=64;ice-channels=2"))
        stage.open("http://station/live")
        assertEquals(listOf("0 connected AAC+ 64 kbps"), ears.told)
        ears.events.clear()

        // Without a word from the server, and slowly.
        answerWith(Made.join((0 until 30).map { Made.mp2(it) }), type = "")
        stage.open("http://station/live")
        assertEquals(listOf("0 connected MP2 192 kbps"), ears.told)
    }

    @Test fun readsAFileNoFasterThanItSounds() {
        answerWith(sound(0, 40 * 60 * 10))
        stage.open("http://station/file.mp3")
        val atOnce = ears.marks.size * 26.1224
        assertTrue("$atOnce", atOnce in 60_000.0..61_000.0)
        stage.pass(60_000)
        val later = ears.marks.size * 26.1224
        assertTrue("$later", later in 119_000.0..121_500.0)
        assertEquals(1, ears.told.size)
    }

    @Test fun repeatsAFileAsOftenAsItIsHeard() {
        for (frames in listOf(1000, 2500)) {
            ears.marks.clear()
            ears.events.clear()
            web.questions.clear()
            val file = sound(0, frames)
            web.answer = { web.reply(file, "audio/mpeg", headers = mapOf("content-length" to "${file.size}")) }
            stage.open("http://station/file.mp3")
            stage.pass(600_000)
            // Never more than a minute ahead, however often it began again.
            val seconds = ears.marks.size * 0.0261224
            assertTrue("$seconds", seconds in 655.0..661.5)
            assertEquals("after each time but the last", web.questions.size - 1, ears.events.count { it == "start over" })
        }
    }

    @Test fun readsAtOnceWhatALiveStationBeginsWith() {
        // Its server ends the connection from time to time, and most of what comes then is known already.
        repeat(8) { i ->
            answerWith(sound(0, 766))
            if (i == 0) stage.open("http://station/live") else stage.pass(1000)
            assertEquals((i + 1) * 765, ears.marks.size)
            stage.pass(11_000)
            web.feed!!.end()
            stage.settle()
        }
        assertFalse("start over" in ears.events)
    }

    @Test fun opensTheNextWhenOneFails() {
        val stage = stage
        web.answer = { q -> if ("bad" in q.url) web.refusal(404) else web.reply(FakeHttp.Feed(sound(0, 40)), "audio/mpeg") }
        val good = Ears(stage.loop)
        val listener = object : WebStream.Listener by ears {
            override fun failed() {
                stage.ears = good
                stage.stream.open("http://station/good", Quality.LOW, good, good)
                stage.loop.forgetRests()
            }
        }
        stage.stream.open("http://station/bad", Quality.LOW, ears, listener)
        val bad = ears
        while (stage.ears !== good) stage.loop.runPosted()
        stage.settle()
        assertTrue(bad.told.isEmpty())
        assertEquals("0 connected MP3 128 kbps", good.told.single())
    }

    @Test fun leavesNothingBehind() {
        web.answer = { q ->
            if (q.url.endsWith("3")) throw IOException("Nobody there")
            web.reply(FakeHttp.Feed(sound(0, 40)), "audio/mpeg")
        }
        val stream = stage.stream
        repeat(5000) { i ->
            stream.open("http://station/${i % 5}", Quality.LOW, ears, ears)
            if (i % 7 == 0 && i % 5 != 3) stream.hold = true
            if (i % 14 == 0) stream.hold = false
            if (i % 3 == 0) while (stage.loop.runPosted()) Unit
        }
        stream.close()
        val limit = System.nanoTime() + 5_000_000_000
        fun loaders() = Thread.getAllStackTraces().filter { it.key.name == "Welle stream" && it.value.any { frame -> "me.ri3d" in frame.className } }
        while (web.open.get() > 0 || loaders().isNotEmpty()) {
            assertTrue("${web.open} ${loaders().keys}", System.nanoTime() < limit)
            while (stage.loop.runPosted()) Unit
            Thread.sleep(1)
        }
        assertTrue(Thread.getAllStackTraces().keys.count { it.name == "Welle stream" } <= 3 * 30)
        val heard = ears.marks.size
        val told = ears.events.size
        Thread.sleep(20)
        while (stage.loop.runPosted()) Unit
        assertEquals(heard, ears.marks.size)
        assertEquals(told, ears.events.size)
        assertNull(ears.told.firstOrNull { it.endsWith("lost") })
    }
}
