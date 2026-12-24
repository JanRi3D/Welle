package me.ri3d.welle.audio

import me.ri3d.welle.data.Loop
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The threads around the [Deck], in real time. */
class TapePlayerTest {
    private val format = Format(Codec.MP3, 8000, 1) // 72 ms a frame
    private val loop = TestLoop()
    private val decoders = FakeDecoders()
    private val speakers = CopyOnWriteArrayList<FakeSpeaker>()
    private var isAwake = false
    private val player = TapePlayer(
        loop, decoders, { rate, bufferMs -> FakeSpeaker(rate, bufferMs * rate / 1000) { loop.now }.also(speakers::add) }, { isAwake = it },
    )
    private val said = ArrayList<String>()

    init {
        player.listener = object : Player.Listener {
            override fun sounding(on: Boolean) {
                said += if (on) "sounding" else "dry"
            }

            override fun filling(percent: Int) = Unit
            override fun text(text: RadioText?) {
                said += "text ${text?.text}"
            }

            override fun slide(slide: Slide?) = Unit
            override fun format(format: Format) = Unit
            override fun undecodable() {
                said += "undecodable"
            }
        }
    }

    @After
    fun close() {
        player.close()
        decoders.freedom.countDown()
    }

    private fun Sink.send(numbers: IntRange) {
        format(format)
        for (n in numbers) frame(FakeDecoders.frame(n))
    }

    private fun waitFor(what: String, isThere: () -> Boolean) = assertTrue("$what: $said", loop.run(5000, isThere))

    private fun threads() = Thread.getAllStackTraces().keys.count { it.name == "Player" && it.isAlive }

    private fun assertAllReleased() {
        waitFor("speakers") { speakers.all { it.isReleased } }
        waitFor("decoders") { decoders.started == decoders.released }
    }

    @Test
    fun `plays and lets go`() {
        val sink = player.open(600, 500)
        assertTrue(isAwake)
        sink.send(1..100)
        sink.text(RadioText("hello"))
        waitFor("sound") { "sounding" in said }
        assertEquals(0, player.behind)
        assertFalse(player.isFull)
        player.pause()
        waitFor("silence") { speakers.last().gain == 0f }
        player.play()
        waitFor("sound again") { speakers.last().gain == 1f }
        player.volume = 7f
        assertEquals(1f, player.volume)
        player.close()
        assertAllReleased()
        assertFalse(isAwake)
        sink.send(1..100)
        loop.run(50)
        assertEquals("nothing is played after that", 1, speakers.size)
        assertFalse(player.spectrum(FloatArray(24)))
    }

    @Test
    fun `many programmes in a hurry`() {
        val before = threads()
        for (i in 0 until 150) {
            val sink = player.open(if (i % 3 == 0) 0 else 600, 200)
            sink.send(1..20)
            sink.text(RadioText("$i"))
            when (i % 7) {
                1 -> player.pause()
                2 -> player.interlude(200).send(1..20)
                3 -> player.back(30)
                4 -> player.live()
                5 -> player.close()
                6 -> {
                    player.interlude(200)
                    player.endInterlude()
                }
            }
            loop.run(i % 5L)
        }
        said.clear()
        val sink = player.open(600, 200)
        sink.send(1..50)
        sink.text(RadioText("last"))
        waitFor("sound") { "sounding" in said }
        assertTrue("$said", said.none { it.startsWith("text ") && it !in listOf("text last", "text null") })
        assertEquals("one at a time", 1, speakers.count { !it.isReleased })
        assertEquals(1, decoders.started - decoders.released)
        assertTrue(threads() <= before + 1)
        player.close()
        assertAllReleased()
    }

    @Test
    fun `a decoder that never comes back`() {
        decoders.names = listOf("hangs", "good")
        val before = threads()
        player.open(600, 500).send(1..200)
        loop.run(100)
        assertFalse("sounding" in said)
        loop.ahead += 15_000
        waitFor("sound of another decoder") { "sounding" in said }
        assertTrue("The thread that hangs cannot say so itself", said.indexOf("dry") in 0 until said.indexOf("sounding"))
        assertTrue(threads() <= before + 2)
        decoders.freedom.countDown()
        waitFor("the end of the thread") { threads() <= before + 1 }
        assertEquals("the other one plays on", 1, decoders.started - decoders.released)
        assertEquals(1, speakers.count { !it.isReleased })
        player.close()
        assertAllReleased()
    }

    @Test
    fun `nobody hears twice what a new connection begins with`() {
        val sink = player.open(0, 300)
        sink.send(1..20)
        waitFor("sound") { speakers.any { 3 in it.heard } }
        loop.ahead += 1000
        sink.send(10..30)
        waitFor("the last") { speakers.any { 28 in it.heard } }
        assertEquals((1..28).toList(), speakers.single().heard.filter { it in 1..28 })
    }

    @Test
    fun `when every decoder hangs it gives up`() {
        decoders.names = List(6) { "hangs" }
        player.open(600, 500).send(1..200)
        repeat(4) {
            loop.run(100)
            assertFalse("undecodable" in said)
            loop.ahead += 15_000
            loop.run(100)
        }
        waitFor("the end of all attempts") { "undecodable" in said }
        loop.ahead += 15_000
        loop.run(100)
        assertEquals(1, said.count { it == "undecodable" })
        assertFalse("sounding" in said)
    }

    @Test
    fun `another source goes on with the programme`() {
        val old = player.open(600, 300)
        old.send(1..20)
        waitFor("sound") { "sounding" in said }
        val new = player.goOn(300)
        old.send(1000..1100)
        old.text(RadioText("old"))
        new.send(21..40)
        new.text(RadioText("new"))
        new.send(41..60)
        waitFor("its text") { "text new" in said }
        assertFalse("text old" in said)
        assertFalse("There is no gap", "dry" in said)
        waitFor("the last") { speakers.any { 58 in it.heard } }
        assertEquals((1..58).toList(), speakers.single().heard.filter { it in 1..58 || it >= 1000 })
    }

    @Test
    fun `an interlude hides the programme`() {
        val main = player.open(600, 300)
        main.send(1..100)
        main.text(RadioText("music"))
        waitFor("music") { "sounding" in said }
        loop.run(50)
        player.back(30)
        said.clear()
        val news = player.interlude(300)
        news.text(RadioText("news"))
        news.send(1000..1100)
        waitFor("news") { "sounding" in said }
        assertEquals(0, player.behind)
        assertEquals(0, player.kept)
        assertEquals("text news", said.last { it.startsWith("text") })
        player.endInterlude()
        said.clear()
        waitFor("music again") { "sounding" in said }
        assertFalse("text news" in said)
    }

    /** A main thread for tests: the one that calls [run]. Its clock can be set ahead. */
    private class TestLoop : Loop {
        private class Later(val at: Long, val action: () -> Unit)

        private val start = System.nanoTime()
        private val posted = LinkedBlockingQueue<() -> Unit>()
        private val laters = ArrayList<Later>()

        @Volatile
        var ahead = 0L

        override val now get() = 1000 + ahead + (System.nanoTime() - start) / 1_000_000

        override fun post(action: () -> Unit) = posted.put(action)

        override fun later(ms: Long, action: () -> Unit): () -> Unit {
            val later = Later(now + ms, action)
            laters += later
            return { laters.remove(later) }
        }

        fun run(ms: Long, isEnough: () -> Boolean = { false }): Boolean {
            val end = System.nanoTime() + ms * 1_000_000
            while (!isEnough()) {
                if (System.nanoTime() >= end) return false
                posted.poll(1, TimeUnit.MILLISECONDS)?.invoke()
                laters.firstOrNull { it.at <= now }?.let {
                    laters.remove(it)
                    it.action()
                }
            }
            return true
        }
    }
}
