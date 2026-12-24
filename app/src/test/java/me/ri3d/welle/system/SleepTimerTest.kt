package me.ri3d.welle.system

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState
import me.ri3d.welle.radio.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private val loop = HandLoop()
    private val left = ArrayList<Boolean>()
    private val timer = SleepTimer(loop) { ready -> left += ready }

    private val plays = RadioState(station = dab(1, "A"), on = true, tuner = TunerState.READY)
    private val paused = plays.copy(on = false, status = Status.PAUSED, kept = 300)
    private val closed = RadioState(station = dab(1, "A"))

    private fun look(state: RadioState, visible: Boolean = false, awaitsNews: Boolean = false) = timer.look(state, visible, awaitsNews)

    @Test
    fun `a radio that plays is in use for ever`() {
        look(plays)
        loop.pass(24 * 60 * MINUTE)
        assertTrue(timer.isInUse)
        assertEquals(emptyList<Boolean>(), left)
    }

    @Test
    fun `a pause may last a quarter of an hour`() {
        look(plays)
        look(paused)
        loop.pass(14 * MINUTE)
        // What is kept grows in the meantime, and that does not count as doing something.
        look(paused.copy(kept = 600, behind = 600))
        assertTrue(timer.isInUse)
        loop.pass(MINUTE)
        assertFalse(timer.isInUse)
        assertEquals("and the radio is closed", listOf(false), left)
        look(closed.copy(status = Status.PAUSED))
        loop.pass(60 * MINUTE)
        assertEquals("only once", 1, left.size)
    }

    @Test
    fun `playing in between starts the time anew`() {
        look(plays)
        look(paused)
        loop.pass(14 * MINUTE)
        look(plays)
        look(paused)
        loop.pass(14 * MINUTE)
        assertTrue(timer.isInUse)
    }

    @Test
    fun `whoever looks at a paused radio can take his time`() {
        look(plays, visible = true)
        look(paused, visible = true)
        loop.pass(60 * MINUTE)
        assertTrue(timer.isInUse)
        look(paused, visible = false)
        loop.pass(15 * MINUTE)
        assertEquals(listOf(false), left)
    }

    @Test
    fun `a radio that is closed is left after a moment`() {
        look(plays)
        look(closed)
        loop.pass(2_000)
        assertTrue("one thing often follows another", timer.isInUse)
        look(plays)
        loop.pass(MINUTE)
        assertTrue(timer.isInUse)
        look(closed)
        loop.pass(3_000)
        assertEquals(listOf(false), left)
    }

    @Test
    fun `it is left after a moment even if it was closed during a pause`() {
        look(plays)
        look(paused)
        loop.pass(MINUTE)
        look(closed.copy(status = Status.PAUSED))
        loop.pass(3_000)
        assertEquals(listOf(false), left)
    }

    @Test
    fun `a pause without a memory lasts as long as any other`() {
        val withAdapter = paused.copy(kept = 0, searched = true)
        val without = withAdapter.copy(station = Station.web("W", "http://w"), tuner = TunerState.NONE)
        for (state in listOf(withAdapter, without)) assertEquals(Patience.SHORT, Patience.of(state, false))
    }

    @Test
    fun `used up data are explained for a while`() {
        val stopped = RadioState(station = Station.web("W", "http://w"), status = Status.DATA_USED_UP)
        assertEquals(Patience.SHORT, Patience.of(stopped, false))
    }

    @Test
    fun `on the screen it is left as well, but stays ready`() {
        look(plays, visible = true)
        look(closed, visible = true)
        loop.pass(3_000)
        assertEquals(listOf(true), left)
        look(closed, visible = false)
        loop.pass(3_000)
        assertEquals("now nobody needs the adapter", listOf(true, false), left)
    }

    @Test
    fun `an order that came to nothing does not hold the service`() {
        timer.startOver()
        look(closed)
        loop.pass(3_000)
        assertEquals(listOf(false), left)
    }

    @Test
    fun `a paused radio that never played is not in use`() {
        look(paused.copy(kept = 0))
        assertFalse(timer.isInUse)
        look(paused.copy(kept = 0), visible = true)
        assertFalse(timer.isInUse)
    }

    @Test
    fun `scanning and traffic news keep it in use`() {
        val scans = closed.copy(scan = ScanState(ScanPhase.RUNNING))
        val news = paused.copy(status = Status.NONE, traffic = dab(2, "B"))
        for (state in listOf(scans, news)) assertEquals(Patience.ENDLESS, Patience.of(state, false))
        look(scans)
        assertTrue(timer.isInUse)
        look(closed.copy(scan = ScanState(ScanPhase.DONE)))
        loop.pass(3_000)
        assertFalse(timer.isInUse)
    }

    @Test
    fun `silence that may end by itself has two hours`() {
        for (status in listOf(Status.NO_SIGNAL, Status.MUTED, Status.TUNING)) assertEquals(Patience.LONG, Patience.of(plays.copy(status = status), false))
        val web = RadioState(station = Station.web("W", "http://w"), on = true)
        assertEquals(Patience.ENDLESS, Patience.of(web, false))
        for (status in listOf(Status.NO_ANSWER, Status.RECONNECTING, Status.CONNECTING)) assertEquals(Patience.LONG, Patience.of(web.copy(status = status), false))
        look(plays.copy(status = Status.NO_SIGNAL))
        loop.pass(60 * MINUTE)
        look(plays.copy(status = Status.TUNING))
        loop.pass(59 * MINUTE)
        assertTrue(timer.isInUse)
        loop.pass(MINUTE)
        assertEquals("searching in vain is not doing something", listOf(false), left)
    }

    @Test
    fun `without an adapter there is less hope`() {
        for (tuner in TunerState.entries - TunerState.READY) assertEquals(Patience.SHORT, Patience.of(plays.copy(status = Status.TUNING, tuner = tuner), false))
        assertEquals("the memory still plays", Patience.ENDLESS, Patience.of(plays.copy(tuner = TunerState.LOST), false))
        assertEquals(Patience.LONG, Patience.of(plays.copy(tuner = TunerState.LOST, status = Status.GOING_ONLINE), false))
        assertEquals(Patience.LONG, Patience.of(plays.copy(tuner = TunerState.LOST, status = Status.BUFFERING, online = true), false))
    }

    @Test
    fun `where Android freezes paused apps the radio is closed before that`() {
        val timer = SleepTimer(loop, longestPause = 9 * MINUTE) { ready -> left += ready }
        timer.look(plays.copy(status = Status.NO_SIGNAL), visible = false, awaitsNews = false)
        loop.pass(60 * MINUTE)
        assertTrue("a radio without a signal is on", timer.isInUse)
        timer.look(paused, visible = false, awaitsNews = true)
        loop.pass(9 * MINUTE)
        assertEquals("not even traffic news come after that", listOf(false), left)
    }

    @Test
    fun `there the pause counts from its beginning, whoever has looked at it`() {
        val timer = SleepTimer(loop, longestPause = 9 * MINUTE) { ready -> left += ready }
        timer.look(plays, visible = true, awaitsNews = false)
        timer.look(paused, visible = true, awaitsNews = false)
        loop.pass(5 * MINUTE)
        timer.look(paused, visible = false, awaitsNews = false)
        loop.pass(3 * MINUTE)
        timer.look(paused, visible = true, awaitsNews = false)
        loop.pass(60 * MINUTE)
        assertTrue(timer.isInUse)
        timer.look(paused, visible = false, awaitsNews = false)
        loop.pass(3_000)
        assertEquals(listOf(false), left)
    }

    @Test
    fun `whoever wants traffic news during a pause gets them for longer`() {
        assertEquals(Patience.LONG, Patience.of(paused, awaitsNews = true))
        assertEquals("they do not come without an adapter", Patience.SHORT, Patience.of(paused.copy(tuner = TunerState.LOST), awaitsNews = true))
        assertEquals("nor on the web", Patience.SHORT, Patience.of(paused.copy(station = Station.web("W", "http://w")), awaitsNews = true))
    }
}
