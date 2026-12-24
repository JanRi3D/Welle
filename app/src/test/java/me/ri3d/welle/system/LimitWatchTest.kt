package me.ri3d.welle.system

import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.FakeMeter
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitWatchTest {
    private val prefs = Prefs(Prefs.Memory())
    private var meter = FakeMeter()
    private var told = 0
    private var mayTell = true
    private fun watch() = LimitWatch(prefs, meter, { mayTell }) { told++ }

    private fun load(isOver: Boolean) {
        meter.isOver = isOver
        meter.add(1000, forDab = false)
    }

    @Test
    fun `the limit is told once, and again when it is reached in another month`() {
        for (choice in listOf(AtLimit.GO_ON, AtLimit.LOW)) {
            prefs.atLimit = choice
            told = 0
            meter = FakeMeter()
            watch()
            load(isOver = false)
            assertEquals(0, told)
            load(isOver = true)
            load(isOver = true)
            assertEquals(1, told)
            load(isOver = false)
            load(isOver = true)
            assertEquals(2, told)
        }
    }

    @Test
    fun `nothing is told at the start, or when the radio stops and says so itself`() {
        load(isOver = true)
        watch()
        load(isOver = true)
        load(isOver = false)
        prefs.atLimit = AtLimit.STOP
        load(isOver = true)
        assertEquals(0, told)
    }

    @Test
    fun `what cannot be told at once is told later, if it still is so`() {
        val watch = watch()
        mayTell = false
        load(isOver = true)
        load(isOver = true)
        assertEquals(0, told)
        mayTell = true
        watch.look()
        watch.look()
        load(isOver = true)
        assertEquals(1, told)

        load(isOver = false)
        mayTell = false
        load(isOver = true)
        load(isOver = false)
        mayTell = true
        watch.look()
        assertEquals(1, told)
    }
}
