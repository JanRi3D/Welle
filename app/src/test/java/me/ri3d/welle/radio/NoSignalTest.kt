package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Spot
import me.ri3d.welle.radio.Bench.Companion.BERLIN
import me.ri3d.welle.radio.Bench.Companion.BRANDENBURG
import me.ri3d.welle.radio.Bench.Companion.FRITZ
import me.ri3d.welle.radio.Bench.Companion.HERE
import me.ri3d.welle.radio.Bench.Companion.ONE
import me.ri3d.welle.radio.Bench.Companion.SALAD
import me.ri3d.welle.system.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoSignalTest {
    private val bench = Bench()
    private val radio = bench.engine
    private val state get() = bench.state
    private val tuned get() = bench.tuner.spot?.khz

    private val stream = "http://one.example/live"

    /** The sound is away every other second. */
    private fun flicker(seconds: Int, whileThat: () -> Boolean = { true }) = repeat(seconds / 2) {
        if (!whileThat()) return
        bench.player.sounds(false)
        bench.pass(1)
        if (!whileThat()) return
        bench.player.sounds()
        bench.receive(1)
    }

    /** Radioeins has a stream, lost its signal, and can be heard over the internet by now. */
    private fun goOnline() {
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.player.sounds(false)
        bench.pass(10)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.web.connects("AAC", 48)
        bench.player.sounds()
        assertTrue(state.online)
        bench.news()
    }

    @Test
    fun `no first sound`() {
        radio.play(ONE)
        bench.pass(4.9)
        assertEquals(Status.TUNING, state.status)
        bench.pass(0.1)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertTrue(state.on)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the way over the internet opens as soon as there is a network`() {
        bench.hear(ONE)
        bench.player.sounds(false)
        bench.pass(12)
        assertEquals(1, bench.online.questions.size)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.online.addresses[ONE.id] = stream
        radio.networkCame()
        assertEquals(Status.GOING_ONLINE, state.status)
        assertEquals(stream, bench.web.url)

        // It breaks before anything could be heard, and there is a network once more.
        bench.web.ear!!.failed()
        assertEquals(Status.NO_SIGNAL, state.status)
        radio.networkCame()
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `a short gap is not mentioned`() {
        bench.hear()
        bench.player.sounds(false)
        bench.pass(1.9)
        assertEquals(Status.NONE, state.status)
        bench.player.sounds()
        bench.pass(10)
        assertEquals(Status.NONE, state.status)
        bench.player.sounds(false)
        bench.pass(2)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `a larger reserve takes longer to fill`() {
        bench.prefs.steady = true
        radio.play(ONE)
        bench.pass(8)
        assertEquals(Status.TUNING, state.status)
        bench.pass(1)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `it tries every other frequency in turn`() {
        val many = Bench.dab("Many", 0x77, BERLIN, BRANDENBURG, HERE)
        bench.library.add(many)
        bench.hear(many)
        bench.news()
        bench.player.sounds(false)
        bench.pass(6.9)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(0.1)
        assertEquals(listOf("tune Many 211648"), bench.news())
        bench.pass(4)
        assertEquals(listOf("tune Many 229072"), bench.news())
        assertEquals(HERE, state.spot)
        bench.pass(4)
        assertEquals(listOf("tune Many 194064"), bench.news())
        bench.pass(9.9)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(0.1)
        assertEquals(listOf("tune Many 211648"), bench.news())
        assertEquals(Status.NO_SIGNAL, state.status)

        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(211648, tuned)
    }

    @Test
    fun `most holes are short, and no reason to look elsewhere`() {
        bench.hear(FRITZ)
        bench.news()
        repeat(3) {
            bench.receive(60)
            bench.player.sounds(false)
            bench.tuner.signal(0)
            bench.pass(6.5)
            assertEquals(Status.NO_SIGNAL, state.status)
            bench.player.sounds()
        }
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `a frequency that never worked is left at once`() {
        radio.play(FRITZ)
        bench.pass(5)
        assertEquals(211648, tuned)
        bench.pass(4)
        assertEquals(194064, tuned)
    }

    @Test
    fun `where something comes in the station gets more time`() {
        radio.play(FRITZ)
        bench.pass(4)
        bench.tuner.signal(1)
        // It was not heard in twelve seconds, so the signal is that of others, or too weak.
        bench.pass(9.9)
        assertEquals(Status.TUNING, state.status)
        assertEquals(194064, tuned)
        bench.pass(0.1)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertEquals(211648, tuned)
        bench.pass(1)
        bench.tuner.signal(2)
        bench.pass(11.9)
        assertEquals(211648, tuned)
        bench.pass(0.1)
        assertEquals(194064, tuned)
    }

    @Test
    fun `the next station begins where the last one was heard`() {
        val other = Bench.dab("Other", 0x78, HERE, BERLIN, BRANDENBURG)
        bench.library.add(other)
        assertEquals(HERE, other.spots.first())
        radio.play(FRITZ)
        bench.pass(5)
        bench.player.sounds()
        assertEquals(BRANDENBURG, state.spot)
        bench.news()
        radio.play(other)
        assertEquals(listOf("open 600 s 600 ms", "tune Other 211648"), bench.news())
        // The next start remembers it, too.
        val next = Bench(prefs = bench.prefs, library = bench.library)
        next.engine.play(ONE)
        next.engine.play(FRITZ)
        assertEquals(BRANDENBURG, next.state.spot)
    }

    @Test
    fun `the station returns on the frequency it was lost on`() {
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(2 + 6 + 10)
        assertEquals(194064, tuned)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        bench.news()
        bench.pass(60)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `it stays where it is if the listener wants that`() {
        bench.prefs.follow = false
        bench.hear(FRITZ)
        bench.news()
        bench.player.sounds(false)
        bench.pass(200)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `following can be switched on and off meanwhile`() {
        bench.prefs.follow = false
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(3)
        bench.prefs.follow = true
        assertEquals(211648, tuned)
        bench.prefs.follow = false
        assertEquals(194064, tuned)
        bench.news()
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `sound from the memory is no proof of reception`() {
        radio.play(FRITZ)
        bench.pass(5 + 3)
        assertEquals(211648, tuned)
        bench.player.behind = 60
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        // Nothing has come in on the second frequency, so the search goes on unheard.
        bench.pass(1)
        assertEquals(194064, tuned)
        bench.pass(10)
        assertEquals(211648, tuned)
        bench.receive(3)
        bench.pass(100)
        assertEquals(211648, tuned)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `whoever is behind does not hear the hole that is coming, but the tuner looks elsewhere by then`() {
        bench.hear(FRITZ)
        bench.player.behind = 300
        bench.receive(20)
        bench.news()
        repeat(6) {
            bench.pass(1)
            bench.tuner.signal(0)
        }
        assertEquals(emptyList<String>(), bench.news())
        repeat(2) {
            bench.pass(1)
            bench.tuner.signal(0)
        }
        assertEquals(listOf("tune Fritz 211648"), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `the same during a pause`() {
        bench.hear(FRITZ)
        bench.receive(20)
        radio.pause()
        bench.receive(5)
        bench.news()
        repeat(8) {
            bench.pass(1)
            bench.tuner.signal(0)
        }
        assertEquals(listOf("tune Fritz 211648"), bench.news())
        bench.receive(2)
        bench.pass(60)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(BRANDENBURG, state.spot)
        assertEquals(Status.PAUSED, state.status)
    }

    @Test
    fun `it goes over the internet when following does not help`() {
        bench.online.addresses[FRITZ.id] = "http://fritz.example/live"
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(9.9)
        assertEquals(0, bench.online.questions.size)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertEquals(211648, tuned)
        bench.news()
        bench.pass(0.1)
        // The search goes on where it is.
        assertEquals(listOf("open 600 s 2500 ms", "web http://fritz.example/live MEDIUM", "tune Fritz 211648"), bench.news())
        assertEquals(Status.GOING_ONLINE, state.status)
        assertFalse(state.online)

        bench.web.connects("AAC", 96)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        assertTrue(state.online)
        assertEquals("AAC 96 kbps", state.stream)
        assertEquals(BERLIN, state.spot)
    }

    @Test
    fun `without the wish nobody asks for a stream`() {
        bench.prefs.online = false
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.pass(200)
        assertEquals(0, bench.online.questions.size)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.prefs.online = true
        bench.pass(0)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `the wish counts from the first moment`() {
        val nowhere = Bench.dab("Nowhere", 0x79)
        bench.library.add(nowhere)
        bench.online.addresses[nowhere.id] = stream
        bench.prefs.online = false
        radio.play(nowhere)
        bench.pass(1)
        assertEquals(Status.TUNING, state.status)
        bench.prefs.online = true
        bench.pass(1)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `a station without a stream is asked for again every minute`() {
        radio.play(ONE)
        bench.pass(9.9)
        assertEquals(0, bench.online.questions.size)
        bench.pass(0.1)
        assertEquals(1, bench.online.questions.size)
        bench.pass(59.9)
        assertEquals(1, bench.online.questions.size)
        bench.pass(0.1)
        assertEquals(2, bench.online.questions.size)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `a signal that comes and goes counts as none before long`() {
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.receive(60)
        val began = bench.loop.now
        flicker(30) { state.status != Status.GOING_ONLINE }
        val seconds = (bench.loop.now - began) / 1000
        assertTrue("$seconds s", seconds in 14..24)
        bench.web.connects()
        bench.player.sounds()
        // Now the antenna has to be good for longer.
        bench.receive(110)
        assertTrue(state.online)
        bench.receive(15)
        assertFalse(state.online)
    }

    @Test
    fun `an internet that is no better is left alone for a while`() {
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.receive(60)
        flicker(30) { state.status != Status.GOING_ONLINE }
        // Nothing comes of it. After ten seconds any sound from the antenna is better.
        bench.pass(10)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.receive(2)
        assertEquals(Status.TUNING, state.status)
        bench.player.sounds()
        bench.news()
        flicker(500)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(1, bench.online.questions.size)
        // Ten minutes later it gets another chance.
        flicker(120)
        assertEquals(2, bench.online.questions.size)
    }

    @Test
    fun `without the internet a signal that comes and goes makes it look elsewhere`() {
        bench.prefs.online = false
        bench.hear(FRITZ)
        bench.receive(60)
        bench.news()
        flicker(30) { tuned == 194064 }
        assertEquals(listOf("tune Fritz 211648"), bench.news())
        assertEquals(Status.NO_SIGNAL, state.status)
        // There is nothing at all.
        bench.pass(4)
        assertEquals(listOf("tune Fritz 194064"), bench.news())
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        flicker(110)
        assertEquals(emptyList<String>(), bench.news())
        // The next time there is.
        flicker(20) { tuned == 194064 }
        assertEquals(211648, tuned)
        bench.pass(1)
        bench.player.sounds()
        bench.receive(300)
        assertEquals(211648, tuned)
        assertEquals(BRANDENBURG, state.spot)
    }

    @Test
    fun `whoever has found another frequency does not need the internet`() {
        bench.online.addresses[FRITZ.id] = stream
        bench.hear(FRITZ)
        bench.receive(20)
        // With so little sound the antenna looks elsewhere first.
        bench.player.sounds(false)
        bench.pass(5.5)
        bench.player.sounds()
        bench.pass(0.5)
        bench.player.sounds(false)
        bench.pass(0.5)
        while (tuned != 211648 && !state.online) bench.pass(0.1)
        bench.player.sounds()
        bench.receive(30)
        assertEquals(Status.NONE, state.status)
        assertFalse(state.online)
        assertEquals(null, bench.web.url)
        assertEquals(BRANDENBURG, state.spot)
    }

    @Test
    fun `nobody looks elsewhere where there is nothing else`() {
        bench.prefs.online = false
        bench.hear(ONE)
        bench.receive(60)
        bench.news()
        flicker(300) { state.status == Status.NONE }
        assertEquals(Status.NONE, state.status)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `an internet that was not needed yet is asked again`() {
        goOnline()
        // It disappoints, so that only the present silence counts, not the gaps before it.
        bench.player.sounds(false)
        bench.web.ear!!.failed()
        bench.player.sounds()
        bench.receive(1)
        flicker(6)
        bench.player.sounds(false)
        bench.news()
        bench.pass(9)
        assertEquals(emptyList<String>(), bench.news())
        bench.pass(2)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `an answer that is not allowed any more`() {
        bench.online.isSlow = true
        bench.hear(ONE)
        bench.receive(60)
        // Sound that comes and goes does not take the question back.
        flicker(30) { bench.online.questions.isEmpty() }
        bench.player.sounds()
        bench.prefs.online = false
        bench.news()
        bench.online.questions.single().second(stream)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `an answer that is not wanted any more`() {
        bench.online.isSlow = true
        radio.play(ONE)
        bench.pass(13)
        val answer = bench.online.questions.single().second

        bench.player.sounds()
        bench.news()
        answer(stream)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.NONE, state.status)

        bench.player.sounds(false)
        bench.pass(10)
        val second = bench.online.questions.last().second
        radio.play(FRITZ)
        bench.news()
        second(stream)
        assertEquals(emptyList<String>(), bench.news())

        radio.play(ONE)
        bench.pass(13)
        val third = bench.online.questions.last().second
        radio.pause()
        bench.news()
        third(stream)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(Status.PAUSED, state.status)
    }

    @Test
    fun `the antenna takes over again after ten good seconds`() {
        goOnline()
        bench.receive(9)
        assertTrue(state.online)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(4, state.signal)
        bench.receive(2)
        assertEquals(listOf("web close", "open 600 s 600 ms", "tune radioeins 194064"), bench.news())
        assertFalse(state.online)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        assertEquals("", state.stream)
    }

    @Test
    fun `whoever is behind keeps their place when the antenna takes over`() {
        goOnline()
        bench.player.behind = 60
        bench.receive(11)
        assertEquals(listOf("web close", "go on 600 ms", "tune radioeins 194064"), bench.news())
        assertFalse(state.online)
        assertEquals(Status.NONE, state.status)
        assertEquals(60, bench.player.behind)
    }

    @Test
    fun `a gap or a weak signal does not count as good`() {
        goOnline()
        bench.receive(8)
        bench.pass(1)
        bench.receive(8)
        bench.pass(1)
        assertTrue(state.online)
        bench.receive(40, level = 1)
        assertTrue(state.online)
        assertEquals(emptyList<String>(), bench.news())
        bench.receive(2, level = 2)
        assertFalse(state.online)
    }

    @Test
    fun `after a return that came too early it waits two minutes`() {
        goOnline()
        bench.receive(11)
        assertEquals(Status.TUNING, state.status)
        bench.player.sounds()
        bench.receive(8)
        bench.player.sounds(false)
        val lost = bench.loop.now
        // The ten seconds of silence are nearly full from the last time.
        bench.pass(0.9)
        assertEquals(Status.NONE, state.status)
        bench.pass(0.2)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.web.connects()
        bench.player.sounds()
        while (state.online) bench.receive(1)
        assertEquals(120.0, (bench.loop.now - lost) / 1000.0, 2.0)
        // This time it stays.
        bench.player.sounds()
        bench.receive(45)
        bench.player.sounds(false)
        bench.pass(6)
        bench.player.sounds()
        assertTrue(state.online)
        bench.receive(11)
        assertFalse(state.online)
    }

    @Test
    fun `it does not wait while the stream is silent too`() {
        goOnline()
        bench.receive(11)
        bench.player.sounds()
        bench.receive(8)
        bench.player.sounds(false)
        bench.pass(2)
        bench.web.connects()
        bench.player.sounds()
        bench.receive(20)
        assertTrue(state.online)
        bench.player.sounds(false)
        assertEquals(Status.BUFFERING, state.status)
        bench.receive(1)
        assertFalse(state.online)
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `a good frequency is not left while it waits`() {
        bench.online.addresses[FRITZ.id] = stream
        bench.hear(FRITZ)
        bench.receive(20)
        flicker(60) { state.status == Status.NONE && !state.online }
        bench.web.connects()
        bench.player.sounds()
        while (tuned != 211648) bench.pass(1)
        bench.receive(60)
        assertTrue(state.online)
        assertEquals(211648, tuned)
        // A weak one may be left for a better one.
        bench.receive(30, level = 1)
        assertTrue(state.online)
        assertEquals(194064, tuned)
    }

    @Test
    fun `while the stream is silent the other frequencies are tried soon`() {
        bench.online.addresses[FRITZ.id] = stream
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(10)
        bench.web.connects()
        bench.player.sounds()
        bench.pass(2)
        assertEquals(194064, tuned)
        bench.pass(3)
        bench.player.sounds(false)
        bench.news()
        bench.pass(2)
        assertEquals(listOf("tune Fritz 211648"), bench.news())
        bench.pass(4 + 2)
        assertEquals(listOf("tune Fritz 194064", "tune Fritz 211648"), bench.news())
        assertEquals(Status.BUFFERING, state.status)
    }

    @Test
    fun `a stream that fails before it sounds`() {
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.pass(13)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.news()
        bench.web.ear!!.failed()
        assertEquals(Status.NO_SIGNAL, state.status)
        assertFalse(state.online)
        // The antenna fills the player again.
        assertEquals(listOf("web close", "open 600 s 600 ms", "tune radioeins 194064"), bench.news())
        bench.pass(59)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.pass(1)
        assertEquals(Status.GOING_ONLINE, state.status)
        assertEquals(2, bench.online.questions.size)
    }

    @Test
    fun `a stream that breaks while it plays`() {
        goOnline()
        bench.web.ear!!.lost()
        assertEquals(Status.NONE, state.status)
        bench.player.sounds(false)
        assertEquals(Status.RECONNECTING, state.status)
        assertTrue(state.online)
        bench.web.ear!!.failed()
        assertEquals(Status.NO_SIGNAL, state.status)
        assertFalse(state.online)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a stream that fails while there is still sound in the memory`() {
        goOnline()
        bench.web.ear!!.failed()
        assertEquals(Status.NONE, state.status)
        assertTrue(state.online)
        assertEquals(listOf("web close"), bench.news())
        bench.player.sounds(false)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertFalse(state.online)
    }

    @Test
    fun `a stream that hangs`() {
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.pass(13)
        bench.web.connects()
        bench.pass(60)
        assertEquals(Status.NO_SIGNAL, state.status)
    }

    @Test
    fun `a stream nobody can decode`() {
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.pass(13)
        bench.player.listener!!.undecodable()
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a DAB station nobody can decode stays online`() {
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.player.listener!!.undecodable()
        bench.pass(8)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.player.sounds()
        bench.receive(50)
        assertTrue(state.online)
        // The device may only have been busy, so there is one more try.
        bench.receive(4)
        assertEquals(Status.TUNING, state.status)
        bench.player.listener!!.undecodable()
        bench.pass(1)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.player.sounds()
        bench.receive(3600)
        assertTrue(state.online)
    }

    @Test
    fun `a device that was only busy returns to the antenna`() {
        bench.online.addresses[ONE.id] = stream
        radio.play(ONE)
        bench.player.listener!!.undecodable()
        bench.pass(8)
        bench.player.sounds()
        assertTrue(state.online)
        // Nothing of it belongs into the memory.
        radio.pause()
        bench.receive(100)
        assertTrue(bench.web.url != null)
        radio.play()
        bench.receive(2)
        assertFalse(state.online)
        bench.player.sounds()
        bench.receive(100)
        assertEquals(Status.NONE, state.status)
        // From now on it is a station like any other.
        bench.player.sounds(false)
        bench.pass(12)
        bench.player.sounds()
        assertTrue(state.online)
        bench.receive(130)
        assertFalse(state.online)
    }

    @Test
    fun `a pause stays a pause after a stream nobody can decode`() {
        goOnline()
        radio.pause()
        bench.player.listener!!.undecodable()
        bench.receive(11)
        assertEquals(Status.PAUSED, state.status)
        assertTrue(bench.player.paused)
        assertEquals(ONE, bench.tuner.station)
        bench.news()
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
        radio.play()
        assertFalse(bench.player.paused)
        assertEquals(listOf("ask", "play"), bench.news())
    }

    @Test
    fun `meanwhile it looks on the other frequencies, too`() {
        bench.online.addresses[FRITZ.id] = "http://fritz.example/live"
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(10)
        bench.player.sounds()
        assertTrue(state.online)
        bench.pass(1)
        assertEquals(194064, tuned)
        bench.pass(10)
        assertEquals(211648, tuned)
        // What looks good gets the time it needs.
        bench.receive(11)
        assertFalse(state.online)
        assertEquals(211648, tuned)
        bench.player.sounds()
        assertEquals(BRANDENBURG, state.spot)
    }

    @Test
    fun `the adapter is unplugged while the radio plays`() {
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.tuner.becomes(TunerState.LOST)
        assertEquals(Status.NONE, state.status)
        assertEquals(0, state.signal)
        bench.player.sounds(false)
        bench.pass(2)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.pass(8)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.player.sounds()
        assertTrue(state.online)

        // It is there again, and proves itself first.
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        assertEquals(listOf("tune radioeins 194064"), bench.news())
        bench.receive(11)
        assertFalse(state.online)
    }

    @Test
    fun `the adapter comes back before anything else helped`() {
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(3)
        bench.tuner.becomes(TunerState.LOST)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.pass(100)
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        assertEquals(listOf("tune Fritz 194064"), bench.news())
        assertEquals(Status.TUNING, state.status)
        bench.pass(5)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertEquals(211648, tuned)
    }

    @Test
    fun `whoever is behind hears the memory to its end without the adapter`() {
        bench.online.addresses[ONE.id] = stream
        bench.online.isSlow = true
        bench.hear(ONE)
        bench.receive(60)
        flicker(30) { bench.online.questions.isEmpty() }
        bench.player.sounds()
        bench.online.questions.single().second(null)
        repeat(6) { radio.back() }
        bench.news()
        bench.tuner.becomes(TunerState.LOST)
        bench.pass(100)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(180, state.behind)
        assertEquals(Status.NONE, state.status)
        bench.player.behind = 0
        bench.player.sounds(false)
        // No message about the adapter in between.
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.pass(4)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.online.questions.last().second(stream)
        assertEquals(stream, bench.web.url)
    }

    @Test
    fun `the adapter comes back during a pause`() {
        goOnline()
        bench.tuner.becomes(TunerState.LOST)
        radio.pause()
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        // The antenna costs nothing.
        bench.receive(11)
        assertEquals(listOf("tune radioeins 194064", "web close", "go on 600 ms", "tune radioeins 194064"), bench.news())
        assertEquals(Status.PAUSED, state.status)
    }

    @Test
    fun `the adapter comes back during a pause that began in a hole`() {
        bench.hear(ONE)
        bench.player.sounds(false)
        bench.pass(1)
        bench.player.kept = 60
        radio.pause()
        bench.tuner.becomes(TunerState.LOST)
        bench.pass(5)
        bench.news()
        bench.tuner.becomes(TunerState.READY)
        assertEquals(listOf("tune radioeins 194064"), bench.news())
        radio.play()
        assertEquals(listOf("ask", "play"), bench.news())
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `there is no adapter at all`() {
        val bench = Bench(tuner = TunerState.NONE)
        bench.online.addresses[ONE.id] = stream
        bench.engine.play(ONE)
        bench.pass(5)
        assertEquals(Status.NO_SIGNAL, bench.state.status)
        bench.pass(8)
        assertEquals(Status.GOING_ONLINE, bench.state.status)
        bench.player.sounds()
        assertTrue(bench.state.online)
        assertEquals(null, bench.tuner.station)
    }

    @Test
    fun `without an adapter every other station goes online at once`() {
        val bench = Bench(tuner = TunerState.NONE)
        bench.online.addresses[ONE.id] = stream
        bench.online.addresses[FRITZ.id] = "http://fritz.example/live"
        bench.engine.play(ONE)
        // The adapter may take a while to start with the car.
        bench.pass(9.9)
        assertEquals(0, bench.online.questions.size)
        bench.pass(0.1)
        assertEquals(Status.GOING_ONLINE, bench.state.status)
        bench.engine.play(FRITZ)
        bench.pass(0.5)
        assertEquals("http://fritz.example/live", bench.web.url)

        // Once it was there, it gets its time again.
        bench.tuner.becomes(TunerState.READY)
        bench.tuner.becomes(TunerState.STARTING)
        bench.engine.play(ONE)
        bench.pass(9.9)
        assertEquals(null, bench.web.url)
        bench.pass(0.1)
        assertEquals(stream, bench.web.url)

        bench.engine.close()
        bench.pass(1000)
        bench.engine.play(ONE)
        bench.pass(9.9)
        assertEquals(null, bench.web.url)
    }

    @Test
    fun `without an adapter it says so only when the internet does not help either`() {
        val bench = Bench(tuner = TunerState.NONE)
        bench.online.isSlow = true
        bench.engine.play(ONE)
        bench.pass(10)
        bench.online.questions.last().second(stream)
        bench.engine.play(FRITZ)
        assertEquals(Status.GOING_ONLINE, bench.state.status)
        bench.pass(2)
        assertEquals(Status.GOING_ONLINE, bench.state.status)
        bench.online.questions.last().second(null)
        assertEquals(Status.TUNING, bench.state.status)
        bench.pass(3)
        assertEquals(Status.NO_SIGNAL, bench.state.status)
        bench.prefs.online = false
        bench.engine.play(ONE)
        assertEquals(Status.TUNING, bench.state.status)
    }

    @Test
    fun `a station without a frequency goes online at once`() {
        val nowhere = Bench.dab("Nowhere", 0x79)
        bench.library.add(nowhere)
        bench.online.addresses[nowhere.id] = stream
        radio.play(nowhere)
        bench.pass(0.5)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `the antenna takes over during a pause, too`() {
        goOnline()
        radio.pause()
        assertEquals(listOf("pause", "let go"), bench.news())
        bench.receive(11)
        assertEquals(listOf("web close", "go on 600 ms", "tune radioeins 194064"), bench.news())
        assertEquals(Status.PAUSED, state.status)
        assertFalse(state.online)
        radio.play()
        assertEquals(listOf("ask", "play"), bench.news())
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a pause that the antenna has ended the detour in does not count for the next one`() {
        goOnline()
        radio.pause()
        bench.receive(11)
        assertFalse(state.online)
        radio.play()
        bench.player.sounds()
        bench.receive(100)
        bench.player.sounds(false)
        bench.pass(10)
        bench.web.connects()
        bench.player.sounds()
        assertTrue(state.online)
        bench.player.sounds(false)
        bench.web.ear!!.lost()
        assertEquals(Status.RECONNECTING, state.status)
        bench.receive(4)
        assertFalse(state.online)
    }

    @Test
    fun `after a pause the tuner stays where the station comes in`() {
        bench.online.addresses[FRITZ.id] = stream
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(10)
        assertEquals(Status.GOING_ONLINE, state.status)
        bench.pass(1)
        while (tuned != 211648) bench.pass(1)
        bench.receive(1)
        radio.pause()
        bench.receive(3)
        bench.news()
        radio.play()
        bench.receive(2)
        assertEquals(211648, tuned)
        assertFalse(state.online)
        bench.player.sounds()
        assertEquals(Status.NONE, state.status)
        assertEquals(BRANDENBURG, state.spot)
    }

    @Test
    fun `a stream that waits for the end of a long pause`() {
        goOnline()
        radio.pause()
        bench.player.isFull = true
        bench.player.behind = 600
        bench.pass(1)
        assertTrue(bench.web.hold)
        bench.news()
        // The memory has no room for what the antenna receives.
        bench.receive(30)
        assertEquals(emptyList<String>(), bench.news())
        bench.player.isFull = false
        radio.play()
        // Either way something will be missing behind what is in the memory, and the antenna costs nothing.
        assertEquals(listOf("ask", "web close", "go on 600 ms", "play"), bench.news().filterNot { it == "go on" || it.startsWith("tune") })
        assertFalse(bench.web.hold)
        assertFalse(state.online)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `a long pause without a signal`() {
        goOnline()
        radio.pause()
        bench.player.isFull = true
        bench.player.behind = 600
        bench.pass(300)
        assertTrue(bench.web.hold)
        bench.player.isFull = false
        radio.play()
        assertFalse(bench.web.hold)
        assertTrue(state.online)
        assertEquals(Status.NONE, state.status)
    }

    @Test
    fun `nothing is searched during a pause`() {
        bench.online.addresses[FRITZ.id] = stream
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(3)
        radio.pause()
        bench.news()
        bench.pass(300)
        assertEquals(emptyList<String>(), bench.news())
        assertEquals(0, bench.online.questions.size)
    }

    @Test
    fun `the listener switches the internet off`() {
        goOnline()
        bench.prefs.online = false
        assertFalse(state.online)
        assertEquals(Status.NO_SIGNAL, state.status)
        assertEquals(listOf("web close", "open 600 s 600 ms", "tune radioeins 194064"), bench.news())
        bench.pass(300)
        assertEquals(1, bench.online.questions.size)
    }

    @Test
    fun `the listener switches the internet off during a pause`() {
        goOnline()
        radio.pause()
        bench.prefs.online = false
        assertTrue(bench.web.hold)
        assertEquals(Status.PAUSED, state.status)
        radio.play()
        assertFalse(state.online)
        assertFalse(bench.web.hold)
        assertEquals(Status.TUNING, state.status)
    }

    @Test
    fun `another station ends everything that was under way`() {
        goOnline()
        radio.play(SALAD)
        assertEquals(listOf("web close", "stop", "open 600 s 2500 ms", "web http://ice.example/salad MEDIUM"), bench.news())
        assertFalse(state.online)
        bench.web.connects()
        bench.player.sounds()
        bench.pass(300)
        assertEquals(emptyList<String>(), bench.news())
    }

    @Test
    fun `nobody goes online for a radio that another app silenced`() {
        bench.prefs.closeForOthers = false
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.focus.becomes(Focus.GONE)
        bench.player.sounds(false)
        bench.pass(100)
        assertEquals(0, bench.online.questions.size)
        assertEquals(Status.MUTED, state.status)
    }

    @Test
    fun `nobody goes online during a phone call either`() {
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.focus.becomes(Focus.BRIEFLY_SILENT)
        bench.player.sounds(false)
        bench.pass(100)
        assertEquals(0, bench.online.questions.size)
        bench.focus.becomes(Focus.FULL)
        bench.pass(1)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `when the other app is through nobody waits any longer`() {
        bench.prefs.closeForOthers = false
        bench.online.addresses[ONE.id] = stream
        bench.hear(ONE)
        bench.focus.becomes(Focus.GONE)
        bench.player.sounds(false)
        bench.pass(30)
        assertEquals(0, bench.online.questions.size)
        bench.focus.becomes(Focus.FULL)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.pass(1)
        assertEquals(Status.GOING_ONLINE, state.status)
    }

    @Test
    fun `pressing the station again starts over`() {
        bench.hear(FRITZ)
        bench.player.sounds(false)
        bench.pass(8)
        assertEquals(211648, tuned)
        radio.play(FRITZ)
        assertEquals(Status.TUNING, state.status)
        assertEquals(194064, tuned)
    }

    @Test
    fun `an ensemble that was found meanwhile is tried`() {
        bench.hear(ONE)
        bench.player.sounds(false)
        bench.tuner.signal(0)
        bench.pass(3)
        assertEquals(Status.NO_SIGNAL, state.status)
        bench.library.add(ONE.copy(spots = ONE.spots + Spot(HERE.khz, 1, "Elsewhere")))
        radio.play(ONE)
        bench.pass(5)
        assertEquals(HERE.khz, tuned)
    }
}
