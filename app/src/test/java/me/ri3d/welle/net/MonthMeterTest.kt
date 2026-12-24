package me.ri3d.welle.net

import me.ri3d.welle.data.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class MonthMeterTest {
    private val prefs = Prefs(Prefs.Memory())
    private val store = PaperStore()
    private val zone = TimeZone.getDefault()
    private var time = 0L

    @Before
    fun setClock() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        time = at("2026-12-24 14:12:00")
    }

    @After
    fun giveClockBack() = TimeZone.setDefault(zone)

    private fun at(text: String) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).parse(text)!!.time
    private fun meter() = MonthMeter(prefs, store, { time })

    @Test
    fun `counts web radio and replaced DAB stations apart`() {
        val meter = meter()
        val told = ArrayList<Usage>()
        meter.changes += { told += it }
        meter.add(1000, forDab = false)
        meter.add(500, forDab = true)
        meter.add(0, forDab = true)
        assertEquals(Usage(web = 1000, dab = 500), meter.month)
        assertEquals(listOf(Usage(1000, 0), Usage(1000, 500)), told)
        assertEquals(at("2026-12-01 00:00:00"), meter.since)
    }

    @Test
    fun `starts a month at midnight on the chosen day`() {
        prefs.dataFromDay = 25
        val meter = meter()
        meter.add(1000, forDab = false)
        assertEquals(at("2026-11-25 00:00:00"), meter.since)
        time = at("2026-12-24 23:59:59")
        meter.add(1, forDab = false)
        assertEquals(1001, meter.month.web)
        time = at("2026-12-25 00:00:00")
        assertEquals(Usage(), meter.month)
        assertEquals(Usage(web = 1001), meter.lastMonth)
        assertEquals(at("2026-12-25 00:00:00"), meter.since)
        meter.add(7, forDab = true)
        assertEquals(Usage(dab = 7), meter.month)
    }

    @Test
    fun `knows the length of months and summer time`() {
        val starts = listOf("2027-01-28", "2027-02-28", "2027-03-28", "2027-04-28", "2028-02-28", "2028-03-28")
        prefs.dataFromDay = 28
        val meter = meter()
        for (day in starts) {
            time = at("$day 00:00:00") - 1
            meter.add(10, forDab = false)
            time += 1
            assertEquals(day, Usage(), meter.month)
            assertEquals(day, at("$day 00:00:00"), meter.since)
        }
    }

    @Test
    fun `forgets the last month after a long break`() {
        val meter = meter()
        meter.add(1000, forDab = false)
        time = at("2027-01-01 00:00:00")
        assertEquals(1000, meter.lastMonth.web)
        time = at("2027-03-05 10:00:00")
        assertEquals(Usage(), meter.month)
        assertEquals(Usage(), meter.lastMonth)
    }

    @Test
    fun `goes on over restarts`() {
        meter().run {
            add(1000, forDab = false)
            add(500, forDab = true)
            flush()
        }
        assertEquals(Usage(1000, 500), meter().month)
        time = at("2027-01-02 08:00:00")
        meter().run {
            assertEquals(Usage(1000, 500), lastMonth)
            add(3, forDab = false)
            flush()
        }
        assertEquals(Usage(1000, 500), meter().lastMonth)
        assertEquals(Usage(3), meter().month)
    }

    @Test
    fun `writes only now and then`() {
        val meter = meter()
        meter.month
        store.writes = 0
        repeat(119) {
            time += 1000
            meter.add(16_000, forDab = false)
        }
        assertEquals(0, store.writes)
        time += 1000
        meter.add(16_000, forDab = false)
        assertEquals("after two minutes", 1, store.writes)
        meter.add(4_900_000, forDab = false)
        assertEquals(1, store.writes)
        meter.add(200_000, forDab = false)
        assertEquals("after five megabytes", 2, store.writes)
        meter.flush()
        assertEquals("nothing new", 2, store.writes)
        meter.add(1, forDab = false)
        meter.flush()
        assertEquals(3, store.writes)
        assertEquals(meter.month, meter().month)
    }

    @Test
    fun `counts while the clock is not set`() {
        time = at("1970-01-01 01:00:00")
        meter().run {
            add(1000, forDab = false)
            flush()
        }
        time = at("2015-06-01 00:00:00")
        val meter = meter()
        meter.add(1000, forDab = false)
        time = at("2026-12-24 14:12:00")
        meter.add(1000, forDab = false)
        assertEquals(Usage(3000), meter.month)
        assertEquals(at("2026-12-01 00:00:00"), meter.since)
    }

    @Test
    fun `starts no new month when the clock is lost and found again`() {
        val meter = meter()
        repeat(5) {
            meter.add(1000, forDab = false)
            time = at("1970-01-01 01:00:00")
            meter.add(1000, forDab = false)
            assertEquals(at("2026-12-01 00:00:00"), meter.since)
            time = at("2026-12-24 14:12:00")
        }
        assertEquals(Usage(10_000), meter.month)
        assertEquals(Usage(), meter.lastMonth)
        time = at("1970-01-01 01:00:00")
        meter.add(1000, forDab = false)
        time = at("2027-01-03 00:00:00")
        assertEquals("a real new month is noticed", Usage(), meter.month)
        assertEquals(Usage(11_000), meter.lastMonth)
    }

    @Test
    fun `starts one new month when the clock swings around midnight`() {
        val meter = meter()
        meter.add(1000, forDab = false)
        repeat(3) {
            time = at("2027-01-01 00:01:00")
            meter.add(1, forDab = false)
            time = at("2026-12-31 23:58:00")
            meter.add(1, forDab = false)
        }
        assertEquals(Usage(6), meter.month)
        assertEquals(Usage(1000), meter.lastMonth)
    }

    @Test
    fun `recovers from a clock that was far ahead`() {
        time = at("2040-05-05 00:00:00")
        val meter = meter()
        meter.add(1000, forDab = false)
        time = at("2026-12-24 14:12:00")
        assertEquals(Usage(1000), meter.month)
        assertEquals(at("2026-12-01 00:00:00"), meter.since)
        time = at("2027-01-01 00:00:00")
        assertEquals(Usage(1000), meter.lastMonth)
    }

    @Test
    fun `keeps what was counted when the day is changed`() {
        val meter = meter()
        meter.add(1000, forDab = false)
        val told = ArrayList<Usage>()
        meter.changes += { told += it }
        for ((day, since) in listOf(28 to "2026-11-28", 10 to "2026-12-10", 24 to "2026-12-24", 25 to "2026-11-25")) {
            prefs.dataFromDay = day
            assertEquals(Usage(1000), meter.month)
            assertEquals(at("$since 00:00:00"), meter.since)
        }
        assertEquals(List(4) { Usage(1000) }, told)
        time = at("2026-12-25 00:00:00")
        assertEquals(Usage(1000), meter.lastMonth)
    }

    @Test
    fun `ends the month before the day is changed`() {
        meter().run {
            add(1000, forDab = false)
            flush()
        }
        time = at("2027-01-05 00:00:00")
        prefs.dataFromDay = 10
        assertEquals(Usage(), meter().month)
        assertEquals(Usage(1000), meter().lastMonth)
    }

    @Test
    fun `tells when the limit is reached`() {
        prefs.dataLimit = 1
        val meter = meter()
        meter.add(999_999, forDab = true)
        assertFalse(meter.isOver)
        meter.add(1, forDab = false)
        assertTrue(meter.isOver)
        prefs.dataLimit = 0
        assertFalse(meter.isOver)
        prefs.dataLimit = 1
        assertTrue(meter.isOver)
        time = at("2027-01-01 00:00:00")
        assertFalse(meter.isOver)
    }
}
