package me.ri3d.welle.system

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.RadioState
import org.junit.Assert.assertEquals
import org.junit.Test

class CarStartTest {
    private val prefs = Prefs(Prefs.Memory())
    private val loop = HandLoop()
    private val start = CarStart(prefs, loop)
    private val full = StartPlan(play = true, show = true)

    private fun plan(on: Boolean = false, inUse: Boolean = on, visible: Boolean = false) = start.plan(on, inUse, visible)
    private fun look(on: Boolean = false, tuner: TunerState = TunerState.NONE, visible: Boolean = false) =
        start.look(RadioState(on = on, tuner = tuner), visible)

    @Test
    fun `Welle comes up and plays`() = assertEquals(full, plan())

    @Test
    fun `the listener decides what is seen and heard`() {
        prefs.showAtStart = false
        assertEquals(StartPlan(play = true), plan())
        prefs.paused = true
        assertEquals(StartPlan(), plan())
        prefs.showAtStart = true
        assertEquals("silent, but there", StartPlan(show = true), plan())
        prefs.startWithCar = false
        assertEquals(StartPlan(), plan())
    }

    @Test
    fun `a radio that is there already only looks for the adapter`() {
        assertEquals(StartPlan(search = true), plan(visible = true))
        assertEquals(StartPlan(search = true), plan(on = true))
        prefs.startWithCar = false
        assertEquals(StartPlan(search = true), plan(inUse = true))
    }

    @Test
    fun `the adapter and the boot are one start`() {
        look(on = true)
        loop.pass(MINUTE)
        look(on = false)
        loop.pass(3 * MINUTE)
        assertEquals("by now another app plays", StartPlan(), plan())
        loop.pass(MINUTE)
        assertEquals(full, plan())
    }

    @Test
    fun `also when Welle was opened by hand`() {
        look(visible = true)
        loop.pass(MINUTE)
        look(visible = false)
        assertEquals(StartPlan(), plan())
    }

    @Test
    fun `a sign that came to nothing leaves it to the next one`() {
        assertEquals("Android did not allow it", full, plan())
        loop.pass(5_000)
        assertEquals(full, plan())
    }

    @Test
    fun `a radio that has been on for long is no start`() {
        look(on = true, tuner = TunerState.READY)
        loop.pass(60 * MINUTE)
        look(on = false, tuner = TunerState.READY)
        assertEquals("paused, and the car radio is late to say that it has booted", StartPlan(search = true), plan(inUse = true))
    }

    @Test
    fun `a loose plug is no start`() {
        look(tuner = TunerState.READY)
        loop.pass(60 * MINUTE)
        look(tuner = TunerState.LOST)
        loop.pass(5_000)
        assertEquals("paused, and another app is on the screen", StartPlan(search = true), plan(inUse = true))
    }

    @Test
    fun `nor is it while the radio is closed`() {
        look(on = true, tuner = TunerState.READY)
        loop.pass(60 * MINUTE)
        look()
        loop.pass(60 * MINUTE)
        start.unplugged()
        loop.pass(5_000)
        assertEquals(StartPlan(), plan())
    }

    @Test
    fun `an adapter that was away for long is a start`() {
        look(on = true, tuner = TunerState.READY)
        loop.pass(60 * MINUTE)
        look(on = true, tuner = TunerState.LOST)
        loop.pass(15 * MINUTE)
        look(on = false)
        loop.pass(MINUTE)
        assertEquals("closed a minute ago because it did not come back", full, plan())
    }
}
