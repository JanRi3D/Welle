package me.ri3d.welle.dab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OperatorTest {
    private val loop = HandLoop()
    private val log = ArrayList<String>()
    private var restarts = 0
    private val operator = Operator(loop) { restarts++ }
    private val events = object : Adapter.Events {
        override fun ready() = operator.ready()
        override fun failed() = Unit
        override fun started(programme: Programme) = operator.started(programme)
        override fun stopped(programme: Programme) = operator.stopped(programme)
        override fun scanning(index: Int) = operator.scanning(index)
        override fun found(station: me.ri3d.welle.data.Station) = Unit
        override fun signal(level: Int) = operator.signal(level)
        override fun trafficNews(sid: Int, on: Boolean) = Unit
    }
    private val adapter = FakeAdapter(loop, events, log)
    private val sink = FakeSink()
    private val one = station("One", 1)
    private val two = station("Two", 2)

    private fun frame() {
        val programme = checkNotNull(adapter.playing)
        programme.format(63, 2, 48000, false, false)
        programme.frame(byteArrayOf(1))
    }

    @Test
    fun `turning the knob quickly ends at the last station and leaves out those between`() {
        operator.start(adapter)
        val sinks = (1..10).map { FakeSink() }
        for (i in 1..10) {
            operator.play(station("S$i", i), if (i % 2 == 0) nine else ten, sinks[i - 1])
            loop.pass(20)
        }
        loop.pass(5000)
        assertEquals(listOf("0 play S1 199360", "700 play S10 178352"), log)
        frame()
        assertEquals(listOf("AAC_960 48000", "frame 1"), sinks[9].log)
        assertTrue(sinks.dropLast(1).all { it.log.isEmpty() })
    }

    @Test
    fun `a station on the same channel comes sooner`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        loop.pass(2000)
        operator.play(two, nine, sink)
        loop.pass(10)
        operator.play(one, nine, sink)
        loop.pass(2000)
        assertEquals(listOf("0 play One 178352", "2000 play Two 178352", "2150 play One 178352"), log)
    }

    @Test
    fun `the station that runs already goes on for a new sink`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        frame()
        val other = FakeSink()
        operator.play(two, ten, other)
        operator.play(one, nine, other)
        frame()
        loop.pass(5000)
        assertEquals(listOf("0 play One 178352"), log)
        assertEquals(listOf("AAC_960 48000", "frame 1"), sink.log)
        assertEquals(listOf("AAC_960 48000", "frame 1"), other.log)
        assertTrue(operator.isPlaying)
    }

    @Test
    fun `a start waits until the adapter has stopped`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        loop.pass(1000)
        operator.stop()
        operator.play(two, nine, sink)
        loop.pass(100)
        operator.stopped(checkNotNull(adapter.playing))
        loop.pass(1)
        assertEquals(listOf("0 play One 178352", "1000 stop", "1100 play Two 178352"), log)
    }

    @Test
    fun `a start does not wait for ever`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        loop.pass(1000)
        operator.stop()
        operator.play(one, nine, sink)
        loop.pass(1000)
        assertEquals(listOf("0 play One 178352", "1000 stop", "1400 play One 178352"), log)
    }

    @Test
    fun `after a scan that was ended early the adapter needs its time`() {
        operator.start(adapter)
        operator.scan(5)
        loop.pass(300)
        operator.stopScan()
        operator.play(one, nine, sink)
        loop.pass(1200)
        assertEquals(listOf("0 scan 5", "300 stopScan"), log)
        operator.ready()
        loop.pass(1)
        assertEquals("1500 play One 178352", log.last())
    }

    @Test
    fun `a scan ends the station first, and comes to its own end`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        loop.pass(1000)
        operator.scan(0)
        operator.stopped(checkNotNull(adapter.playing))
        assertEquals(listOf("0 play One 178352", "1000 stop", "1000 scan 0"), log)
        assertTrue(operator.isScanning)
        operator.scanning(0)
        operator.scanning(1)
        operator.scanning(41)
        assertFalse(operator.isScanning)
        operator.play(one, nine, sink)
        assertEquals(3, log.size)
        operator.ready()
        assertEquals("1000 play One 178352", log.last())
    }

    @Test
    fun `the next adapter goes on with the station or where the scan was`() {
        operator.play(one, nine, sink)
        assertTrue(log.isEmpty())
        operator.start(adapter)
        operator.leave()
        operator.start(adapter)
        assertEquals(listOf("0 play One 178352", "0 play One 178352"), log)
        loop.pass(1000)
        operator.scan(3)
        operator.stopped(checkNotNull(adapter.playing))
        operator.scanning(3)
        operator.scanning(4)
        operator.leave()
        loop.pass(5000)
        operator.start(adapter)
        assertEquals("6000 scan 4", log.last())
    }

    @Test
    fun `a station that stays silent is tuned again, then the adapter starts afresh, more and more rarely`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        operator.signal(4)
        loop.pass(14_000)
        assertEquals(1, log.size)
        loop.pass(2000)
        assertEquals("15000 retune 178352", log.last())
        loop.pass(13_000)
        assertEquals(0, restarts)
        loop.pass(2000)
        assertEquals(1, restarts)
        loop.pass(28_000)
        assertEquals(2, log.size)
        loop.pass(2000)
        assertEquals("60000 retune 178352", log.last())
        loop.pass(3_600_000)
        assertTrue("$restarts", restarts in 8..12)
    }

    @Test
    fun `the first silence with reception is taken care of soon, however long there was none`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        loop.pass(3_600_000)
        assertEquals(1, log.size)
        val before = restarts
        operator.signal(3)
        loop.pass(16_000)
        assertEquals("3615000 retune 178352", log.last())
        assertEquals(before, restarts)
    }

    @Test
    fun `a tunnel is no reason to do anything, a very long one may be none`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        repeat(10) {
            operator.signal(3)
            frame()
            loop.pass(1000)
        }
        operator.signal(0)
        loop.pass(80_000)
        assertEquals(1, log.size)
        operator.signal(2)
        repeat(3) {
            frame()
            loop.pass(3000)
        }
        operator.signal(0)
        loop.pass(80_000)
        assertEquals(1, log.size)
        assertEquals(0, restarts)
        loop.pass(20_000)
        assertEquals(1, restarts)
        loop.pass(3_600_000)
        assertTrue("$restarts", restarts in 8..12)
        assertEquals(1, log.size)
    }

    @Test
    fun `without reception the adapter is left alone more and more, even if the radio looks on other channels`() {
        operator.start(adapter)
        repeat(100) {
            operator.play(one, ten, sink)
            loop.pass(6_000)
            operator.play(one, nine, sink)
            loop.pass(30_000)
        }
        assertTrue("$restarts", restarts in 12..20)

        operator.signal(3)
        operator.signal(0)
        val before = restarts
        operator.play(one, ten, sink)
        loop.pass(16_000)
        assertEquals(before + 1, restarts)
    }

    @Test
    fun `a scan that hangs starts the adapter afresh, a silent radio does not`() {
        operator.start(adapter)
        operator.scan(0)
        repeat(41) {
            operator.scanning(it)
            loop.pass(30_000)
        }
        assertEquals(0, restarts)
        loop.pass(60_000)
        assertEquals(1, restarts)
        operator.stopScan()
        operator.ready()
        loop.pass(3_600_000)
        assertEquals(1, restarts)
        assertTrue(loop.isIdle)
    }

    @Test
    fun `it knows when the adapter is on the wished channel`() {
        operator.start(adapter)
        operator.play(one, nine, sink)
        assertFalse(operator.isTuned)
        operator.started(checkNotNull(adapter.playing))
        assertTrue(operator.isTuned)
        loop.pass(1000)
        operator.play(two, nine, sink)
        assertTrue(operator.isTuned)
        loop.pass(1000)
        operator.play(two, ten, sink)
        assertFalse(operator.isTuned)
        operator.started(checkNotNull(adapter.playing))
        assertTrue(operator.isTuned)
        operator.stop()
        assertFalse(operator.isTuned)
    }
}
