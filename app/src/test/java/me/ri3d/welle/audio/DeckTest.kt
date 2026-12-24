package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays with a clock, a station, decoders and speakers of its own, so that hours take a moment. */
class DeckTest {
    private val dab = Format(Codec.AAC_960, 48000, 2, sbr = true) // 40 ms
    private val low = Format(Codec.AAC_960, 32000, 2, sbr = true) // 60 ms
    private val web = Format(Codec.MP3, 48000, 2) // 24 ms

    private var now = 1_000_000L
    private val decoders = FakeDecoders()
    private val speakers = ArrayList<FakeSpeaker>()
    private var speakersFail = 0
    private val said = ArrayList<String>()
    private val levels = Levels()
    private val spectrum = Spectrum { now }
    private val deck = Deck(
        Unpacker(decoders) { now }, levels, spectrum,
        { rate, bufferMs -> if (speakersFail-- > 0) null else FakeSpeaker(rate, bufferMs * rate / 1000) { now }.also(speakers::add) },
        { now }, { now += it }, { programme, news -> if (programme === this.programme) news(Listener()) },
    )
    private var due = 0L
    private var volume = 1f
    private var programme: Programme? = null

    /** Sends frames with numbers that go up. [ahead] is how much of it comes at once. */
    private inner class Station(val tape: Tape, val format: Format, val ppm: Double = 0.0, val portion: Int = 3) {
        var number = 0
        var isOn = true
        private var next = now.toDouble()

        init {
            tape.format(format)
        }

        fun send(count: Int) = repeat(count) { tape.frame(FakeDecoders.frame(++number and 0x7fff)) }

        fun tick() {
            while (next <= now) {
                next += portion * format.frameUs / 1000.0 / (1 + ppm / 1e6)
                if (isOn) send(portion)
            }
        }
    }

    private lateinit var station: Station

    private fun open(keep: Int = 600, reserveMs: Long = 1000, format: Format = dab, ppm: Double = 0.0, portion: Int = 3): Programme {
        val programme = Programme(Tape(Long.MAX_VALUE, 24_000_000), keep, reserveMs * 1000) { now }
        this.programme = programme
        station = Station(programme.tape, format, ppm, portion)
        deck.hasOrders = true
        return programme
    }

    private fun order(what: Programme.() -> Unit) {
        programme!!.what()
        deck.hasOrders = true
    }

    private fun pass(ms: Long, tick: Long = 2) {
        val end = now + ms
        while (now < end) {
            station.tick()
            if (now >= due || deck.hasOrders) {
                deck.hasOrders = false
                val wait = deck.step(programme, volume)
                due = if (wait == Deck.FOREVER) wait else now + wait
            }
            now += tick
        }
    }

    /** What was heard on all speakers: the numbers of the frames, each only once. */
    private fun heard(): List<Int> {
        val all = ArrayList<Int>()
        for (speaker in speakers) {
            speaker.advance()
            for (number in speaker.heard) if (all.lastOrNull() != number) all += number
        }
        return all.filter { it != 0 }
    }

    private fun assertWhole(numbers: List<Int>) {
        for ((a, b) in numbers.zipWithNext()) assertEquals("after $a", a + 1, b)
    }

    private inner class Listener : Player.Listener {
        override fun sounding(on: Boolean) {
            said += if (on) "sounding" else "dry"
        }

        override fun filling(percent: Int) {
            said += "filling $percent"
        }

        override fun text(text: RadioText?) {
            said += "text ${text?.text}"
        }

        override fun slide(slide: Slide?) {
            said += "slide ${slide?.id}"
        }

        override fun format(format: Format) {
            said += "format ${format.codec} ${format.rate}"
        }

        override fun undecodable() {
            said += "undecodable"
        }
    }

    // Starting

    @Test
    fun `starts when the reserve is there`() {
        open(reserveMs = 1000)
        pass(900)
        assertTrue(said.toString(), said.none { it == "sounding" })
        assertTrue(said.last().startsWith("filling "))
        pass(500)
        assertEquals("sounding", said.last())
        val percents = said.filter { it.startsWith("filling") }.map { it.substringAfter(' ').toInt() }
        assertEquals(percents.sorted(), percents)
        assertTrue(percents.all { it in 0..99 })
        assertTrue(said.indexOf("text null") in 0 until said.indexOf("sounding"))
        assertTrue(said.indexOf("slide null") in 0 until said.indexOf("sounding"))
        assertTrue("format AAC_960 48000" in said)
        pass(20_000)
        assertWhole(heard())
        assertEquals(1, heard().first())
        // One second behind the station, plus what comes as a portion.
        assertEquals(20.4, heard().last() * 0.04, 0.4)
        assertEquals(1, said.count { it == "sounding" })
        assertEquals(1, speakers.size)
    }

    @Test
    fun `a burst makes it start sooner and is played from the beginning`() {
        val programme = open(reserveMs = 3000, format = web)
        pass(100)
        station.send(500) // 12 s
        pass(600)
        assertTrue("sounding" in said)
        assertTrue(programme.isLive)
        pass(20_000)
        assertEquals(1, heard().first())
        assertWhole(heard())
        assertEquals(0, programme.behind)
        assertTrue(programme.tape.endUs - programme.placeUs > 11_000_000)
    }

    @Test
    fun `glides in and out`() {
        open()
        pass(5000)
        val speaker = speakers.single()
        assertEquals(1f, speaker.gain)
        assertTrue("${speaker.steps.drop(1).max()}", speaker.steps.drop(1).max() <= 0.26f)
        order { pause() }
        pass(100)
        assertEquals(0f, speaker.gain)
        order { play() }
        pass(300)
        assertEquals(1f, speaker.gain)
        volume = 0.3f
        deck.hasOrders = true
        pass(100)
        assertEquals(0.3f, speaker.gain)
        assertTrue(speaker.steps.drop(1).max() <= 0.26f)
        assertTrue(spectrum.read(FloatArray(24)))
        volume = 0f
        deck.hasOrders = true
        pass(300)
        assertFalse("nothing is heard", spectrum.read(FloatArray(24)))
        volume = 1f
        deck.hasOrders = true
        pass(100)
        assertTrue(spectrum.read(FloatArray(24)))
    }

    // Pause and time

    @Test
    fun `pausing loses nothing and repeats nothing`() {
        val programme = open()
        pass(3000)
        for (i in 0 until 20) {
            order { pause() }
            pass(37L * i + 1)
            val place = programme.placeUs
            pass(900)
            assertEquals("it stands still", place, programme.placeUs)
            assertFalse(spectrum.read(FloatArray(24)))
            order { play() }
            pass(700L + 13 * i)
        }
        assertWhole(heard())
        assertEquals(1, said.count { it == "sounding" })
        assertEquals("one speaker is enough", 1, speakers.size)
        // It takes 50 ms to fade out.
        val away = (0 until 20).sumOf { 37 * it + 901 - 50 } / 1000.0
        assertEquals(away, programme.behind.toDouble(), 1.0)
    }

    @Test
    fun `goes back and to live`() {
        val programme = open()
        pass(60_000)
        val at = heard().last()
        order { back(30) }
        assertEquals(30, programme.behind)
        pass(1000)
        assertEquals(30, programme.behind)
        val numbers = heard()
        val gap = numbers.zipWithNext().single { (a, b) -> b != a + 1 }
        assertEquals(750.0, (gap.first - gap.second).toDouble(), 3.0)
        assertEquals(at.toDouble(), gap.first.toDouble(), 2.0)
        assertTrue("after a short gap it sounds again", numbers.last() > gap.second + 10)
        pass(10_000)
        assertEquals(30, programme.behind)
        order { live() }
        pass(1000)
        assertEquals(0, programme.behind)
        assertTrue(programme.isLive)
        assertEquals(72.0 - 1, heard().last() * 0.04, 0.5)
        assertEquals("the listener is not told of jumps", 1, said.count { it == "sounding" })
        assertFalse("dry" in said)
        assertEquals("one decoder for all of it", 1, decoders.started)
        assertTrue(speakers.dropLast(1).all { it.isReleased })
    }

    @Test
    fun `goes back while paused`() {
        val programme = open()
        pass(60_000)
        order { pause() }
        pass(5000)
        order { back(30) }
        order { back(10) }
        pass(3000)
        assertEquals(48, programme.behind)
        val count = heard().size
        pass(5000)
        assertEquals("still paused", count, heard().size)
        order { play() }
        pass(1000)
        val gap = heard().zipWithNext().single { (a, b) -> b != a + 1 }
        assertEquals(1000.0, (gap.first - gap.second).toDouble(), 3.0)
    }

    @Test
    fun `a pause that is too long goes on at the oldest second`() {
        val programme = open(keep = 60)
        pass(10_000)
        order { pause() }
        pass(200_000, tick = 20)
        assertTrue(programme.isFull)
        order { play() }
        pass(3000)
        val gap = heard().zipWithNext().single { (a, b) -> b != a + 1 }
        assertTrue("$gap", gap.second > gap.first + 2000)
        assertTrue("${programme.behind}", programme.behind in 60..75)
    }

    // Trouble with the station

    @Test
    fun `runs dry and recovers`() {
        open(reserveMs = 2000)
        pass(10_000)
        station.isOn = false
        pass(5000)
        assertEquals(1, said.count { it == "dry" })
        assertEquals("dry", said.last { !it.startsWith("filling") })
        assertEquals("every frame that came was heard", station.number, heard().last())
        assertEquals("it fades out", 0f, speakers.last().gain)
        station.isOn = true
        pass(1500)
        assertEquals(1, said.count { it == "sounding" })
        assertTrue(said.last().startsWith("filling"))
        pass(1500)
        assertEquals(2, said.count { it == "sounding" })
        pass(5000)
        assertWhole(heard())
        assertTrue(programme!!.isLive)
    }

    @Test
    fun `runs dry and goes on at another rate`() {
        open(reserveMs = 2000)
        pass(10_000)
        station.isOn = false
        pass(5000)
        station = Station(programme!!.tape, low).also { it.number = station.number }
        pass(1500)
        assertEquals("the reserve comes first", 1, said.count { it == "sounding" })
        pass(1500)
        assertEquals(2, said.count { it == "sounding" })
        pass(5000)
        assertWhole(heard())
        assertEquals(listOf(48000, 32000), speakers.map { it.rate })
        assertEquals(1, said.count { it == "dry" })
    }

    @Test
    fun `short gaps are not noticed`() {
        open(reserveMs = 2000)
        pass(10_000)
        repeat(5) {
            station.isOn = false
            pass(1000)
            station.send(25)
            station.isOn = true
            pass(3000)
        }
        assertFalse("dry" in said)
        assertWhole(heard())
        assertEquals(1f, speakers.single().gain)
    }

    @Test
    fun `another rate in the middle`() {
        open()
        pass(5000)
        val before = station.number
        station = Station(programme!!.tape, low).also { it.number = before }
        pass(5000)
        station = Station(programme!!.tape, dab).also { it.number = station.number }
        pass(5000)
        assertWhole(heard())
        assertEquals(listOf(48000, 32000, 48000), speakers.map { it.rate })
        assertEquals(listOf("format AAC_960 48000", "format AAC_960 32000", "format AAC_960 48000"), said.filter { it.startsWith("format") })
        assertFalse("dry" in said)
        assertEquals(1, said.count { it == "sounding" })
    }

    @Test
    fun `the clocks of ten hours`() {
        // As much as they differ in ten hours, in one.
        for (ppm in listOf(-1200.0, 1200.0)) {
            val programme = open(keep = 0, format = Format(Codec.MP3, 8000, 1), ppm = ppm, portion = 1)
            pass(3000)
            said.clear()
            pass(3_600_000L, tick = 25)
            assertFalse("$ppm", "dry" in said)
            val waiting = (programme.tape.endUs - programme.placeUs) / 1000
            assertTrue("$ppm: $waiting", waiting in 500..2500)
        }
    }

    @Test
    fun `far too much is left out in a quiet moment`() {
        val programme = open(keep = 0)
        pass(100_000, tick = 5)
        station.send(500) // 20 s at once
        pass(200_000, tick = 5)
        assertTrue("${programme.tape.endUs - programme.placeUs}", programme.tape.endUs - programme.placeUs < 3_000_000)
        assertFalse("dry" in said)
        val gap = heard().zipWithNext().single { (a, b) -> b != a + 1 }
        assertEquals(500.0, (gap.second - gap.first).toDouble(), 30.0)
        assertEquals(1, speakers.size)
    }

    @Test
    fun `nothing is left out while nothing comes`() {
        // Whenever the network breaks after the burst, the memory lasts until it is back.
        for (second in 25..75 step 5) {
            val programme = open(keep = 0)
            pass(60_000, tick = 5)
            station.send(500)
            said.clear()
            pass(second * 1000L, tick = 5)
            val waiting = (programme.tape.endUs - programme.placeUs) / 1000
            station.isOn = false
            pass(waiting - 1500, tick = 5)
            assertFalse("$second s: $waiting ms were there", "dry" in said)
        }
    }

    // Trouble with the device

    @Test
    fun `a speaker that fails is replaced`() {
        open()
        speakersFail = 5
        pass(5000)
        assertEquals(1, speakers.size)
        assertEquals(1, heard().first())
        speakers.last().isDead = true
        pass(2000)
        assertEquals(2, speakers.size)
        assertTrue(speakers[0].isReleased)
        speakers.last().isStuck = true
        pass(7000)
        assertEquals(3, speakers.size)
        // What was in the speaker when it died was not heard, so it comes again, with a little of what was.
        val numbers = heard()
        assertEquals((1..numbers.last()).toList(), numbers.distinct().sorted())
        assertTrue(numbers.zipWithNext().all { (a, b) -> b - a in -3..1 })
        assertEquals(1, said.count { it == "sounding" })
    }

    @Test
    fun `a device without a speaker is not asked all the time`() {
        open()
        speakersFail = Int.MAX_VALUE
        pass(60_000)
        assertTrue("${Int.MAX_VALUE - speakersFail}", Int.MAX_VALUE - speakersFail in 20..60)
        speakersFail = 0
        pass(5000)
        assertEquals("sounding", said.last { it == "sounding" || it == "dry" })
    }

    @Test
    fun `broken frames are not noticed`() {
        decoders.breaks = setOf(100, 150, 151)
        open()
        pass(15_000)
        val numbers = heard()
        assertEquals((numbers.first()..numbers.last()).toList() - decoders.breaks, numbers)
        assertFalse("dry" in said)
        assertEquals(1, speakers.size)
    }

    @Test
    fun `a decoder that is gone for a while`() {
        open()
        pass(5000)
        decoders.dead = true
        pass(1500)
        assertFalse("not worth mentioning", "dry" in said)
        pass(8000)
        assertEquals("dry", said.last())
        decoders.dead = false
        pass(8000)
        assertEquals("sounding", said.last())
        assertFalse("undecodable" in said)
        assertWhole(heard())
    }

    @Test
    fun `says so when nothing can play it`() {
        decoders.names = listOf("throws at once")
        open()
        pass(20_000)
        assertEquals(1, said.count { it == "undecodable" })
        assertFalse("sounding" in said)
        assertTrue(said.last().startsWith("undecodable") || said.last().startsWith("format"))
        assertEquals(decoders.started, decoders.released)
    }

    // Texts

    @Test
    fun `texts and slides come with their sound`() {
        val programme = open()
        val tape = programme.tape
        tape.text(RadioText("first"))
        pass(500)
        assertTrue("belongs to the first sound", "text first" in said)
        pass(9500)
        tape.text(RadioText("second"))
        tape.slide(Slide(ByteArray(9), 7))
        val at = tape.endUs
        pass(600)
        assertFalse("text second" in said)
        pass(700)
        assertTrue("text second" in said && "slide 7" in said)
        assertTrue(programme.placeUs >= at)
        order { back(5) }
        pass(100)
        assertEquals("text first", said.last { it.startsWith("text") })
        assertEquals("slide null", said.last { it.startsWith("slide") })
        order { live() }
        pass(500)
        assertEquals("text second", said.last { it.startsWith("text") })
    }

    // Other programmes

    @Test
    fun `an interlude and back to live`() {
        val main = open()
        main.tape.text(RadioText("music"))
        pass(20_000)
        val old = station
        val last = old.number
        main.tape.isRecording = false
        val extra = open(keep = 0, reserveMs = 500)
        station.number = 10_000
        extra.tape.text(RadioText("jam on the A 8"))
        pass(8000)
        assertEquals("text jam on the A 8", said.last { it.startsWith("text") })
        assertEquals(2, said.count { it == "sounding" })
        val news = heard().filter { it > 10_000 }
        assertWhole(news)
        assertTrue(news.size > 170)
        extra.tape.close()
        programme = main
        main.resume()
        deck.hasOrders = true
        old.number = 20_000
        station = Station(main.tape, dab).also { it.number = 20_000 }
        pass(5000)
        assertEquals("text music", said.last { it.startsWith("text") })
        assertEquals(3, said.count { it == "sounding" })
        val after = heard().filter { it > 20_000 }
        assertWhole(after)
        assertEquals("what was missed is not made up for", 20_001, after.first())
        assertFalse("dry" in said)
        assertEquals(0, main.behind)
        order { back(20) }
        pass(1000)
        assertTrue(heard().last() < last)
    }

    @Test
    fun `an interlude and back to an older place`() {
        val main = open()
        pass(60_000)
        order { back(30) }
        pass(5000)
        main.tape.isRecording = false
        val old = station
        val before = heard()
        open(keep = 0, reserveMs = 500)
        station.number = 10_000
        pass(5000)
        programme = main
        main.resume()
        station = old
        deck.hasOrders = true
        pass(3000)
        // The frame in the middle of which it stopped comes in two parts.
        val after = heard().drop(before.size).filter { it < 10_000 }.distinct()
        assertWhole(after)
        assertTrue("${before.last()} ${after.first()}", after.first() - before.last() in 0..2)
        assertTrue("${main.behind}", main.behind in 29..31)
    }

    @Test
    fun `other stations in a hurry`() {
        repeat(200) {
            open()
            pass(10L + it * 7 % 300)
        }
        pass(5000)
        assertEquals(1, said.count { it == "sounding" })
        assertEquals(1, speakers.count { !it.isReleased })
        assertEquals(decoders.started - 1, decoders.released)
        programme = null
        deck.hasOrders = true
        pass(100)
        assertTrue(speakers.all { it.isReleased })
        assertEquals(decoders.started, decoders.released)
    }
}
