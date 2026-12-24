package me.ri3d.welle.system

import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_F5
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
import android.view.KeyEvent.KEYCODE_POWER
import android.view.KeyEvent.KEYCODE_VOLUME_DOWN
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Prefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyWheelTest {
    private val prefs = Prefs(Prefs.Memory())
    private val loop = HandLoop()
    private val wheel = wheel(prefs, loop)
    private var told = 0

    init {
        wheel.changes += { told++ }
    }

    @Test
    fun `an assignment is saved and told`() {
        wheel.assign(Job.KEEP, KEYCODE_F5)
        assertEquals(1, told)
        assertEquals(KEYCODE_F5, wheel(prefs).keyFor(Job.KEEP))
        wheel.swap()
        assertEquals(2, told)
        assertTrue(prefs.wheelSwapped)
        assertEquals(Job.PREVIOUS, wheel(prefs).press(KEYCODE_MEDIA_NEXT, Way.KEY))
    }

    @Test
    fun `a restored backup counts at once`() {
        wheel.assign(Job.KEEP, KEYCODE_F5)
        val saved = prefs.all()
        wheel.assign(Job.KEEP, null)
        wheel.swap()
        prefs.replaceAll(saved)
        assertEquals(KEYCODE_F5, wheel.keyFor(Job.KEEP))
        assertEquals(Job.NEXT, wheel.press(KEYCODE_MEDIA_NEXT, Way.KEY))
    }

    @Test
    fun `keys that must keep their meaning cannot be assigned or learned`() {
        val learned = ArrayList<Int>()
        wheel.learner = { learned += it }
        for (key in listOf(KeyEvent.KEYCODE_HOME, KEYCODE_BACK, KEYCODE_POWER, KEYCODE_VOLUME_DOWN, KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_UNKNOWN)) {
            wheel.assign(Job.OPEN, key)
            assertNull(wheel.keyFor(Job.OPEN))
            assertNull(wheel.press(key, Way.KEY))
        }
        assertEquals(emptyList<Int>(), learned)
        assertEquals(0, told)
    }

    @Test
    fun `a learner gets every button, and nothing else happens`() {
        val learned = ArrayList<Int>()
        wheel.learner = { learned += it }
        assertNull(wheel.press(KEYCODE_F5, Way.KEY))
        assertNull(wheel.press(KEYCODE_MEDIA_NEXT, Way.MEDIA_BUTTON))
        assertEquals(listOf(KEYCODE_F5, KEYCODE_MEDIA_NEXT), learned)
        wheel.learner = null
        assertEquals(Job.NEXT, wheel.press(KEYCODE_MEDIA_NEXT, Way.MEDIA_BUTTON))
    }

    @Test
    fun `what a learner heard does not do its new job as soon as the broadcast follows`() {
        wheel.learner = { key ->
            wheel.learner = null
            wheel.assign(Job.KEEP, key)
        }
        assertNull(wheel.press(KEYCODE_F5, Way.KEY))
        loop.pass(50)
        assertNull(wheel.press(KEYCODE_F5, Way.MEDIA_BUTTON))
        loop.pass(1000)
        assertEquals(Job.KEEP, wheel.press(KEYCODE_F5, Way.MEDIA_BUTTON))
    }

    @Test
    fun `a press that arrives as key and as broadcast counts once`() {
        assertEquals(Job.NEXT, wheel.press(KEYCODE_MEDIA_NEXT, Way.KEY))
        loop.pass(120)
        assertNull(wheel.press(KEYCODE_MEDIA_NEXT, Way.COMMAND))
        assertNull(wheel.press(KEYCODE_MEDIA_NEXT, Way.COMMAND_ACTION))
        loop.pass(300)
        assertEquals(Job.NEXT, wheel.press(KEYCODE_MEDIA_NEXT, Way.COMMAND))
    }

    @Test
    fun `the same press can have another code on another way`() {
        assertEquals(Job.PAUSE, wheel.press(KEYCODE_MEDIA_PLAY_PAUSE, Way.MEDIA_BUTTON))
        loop.pass(20)
        assertNull(wheel.press(KEYCODE_MEDIA_PAUSE, Way.COMMAND))
    }

    @Test
    fun `quick presses all count`() {
        repeat(4) {
            assertEquals(Job.NEXT, wheel.press(KEYCODE_MEDIA_NEXT, Way.KEY))
            loop.pass(20)
            assertNull(wheel.press(KEYCODE_MEDIA_NEXT, Way.COMMAND))
            loop.pass(80)
        }
        assertEquals(Job.PREVIOUS, wheel.press(KEYCODE_MEDIA_PREVIOUS, Way.COMMAND))
    }

    @Test
    fun `play and pause keep their meaning unless the button was chosen for both`() {
        assertEquals(true, wheel.wantsSound(KEYCODE_MEDIA_PLAY))
        assertEquals(false, wheel.wantsSound(KEYCODE_MEDIA_PAUSE))
        assertNull(wheel.wantsSound(KEYCODE_MEDIA_PLAY_PAUSE))
        wheel.assign(Job.PAUSE, KEYCODE_MEDIA_PLAY)
        assertNull(wheel.wantsSound(KEYCODE_MEDIA_PLAY))
    }

    @Test
    fun `a radio that plays gets every button`() {
        for (way in Way.entries) for (job in Job.entries) assertTrue(isMeant(job, null, way, isHeard = true, inUse = true, othersPlay = true))
    }

    @Test
    fun `a paused radio leaves the buttons to the app that plays`() {
        fun meant(job: Job, way: Way) = isMeant(job, null, way, isHeard = false, inUse = true, othersPlay = true)
        assertFalse(meant(Job.NEXT, Way.MEDIA_BUTTON))
        assertFalse(meant(Job.PAUSE, Way.COMMAND))
        assertTrue("the system sent it to us and to nobody else", meant(Job.PAUSE, Way.MEDIA_BUTTON))
        assertFalse("a launcher asks one app after the other", meant(Job.PAUSE, Way.BUTTON_FOR_ALL))
        assertTrue(meant(Job.OPEN, Way.COMMAND))
        assertTrue(isMeant(Job.NEXT, null, Way.MEDIA_BUTTON, isHeard = false, inUse = true, othersPlay = false))
    }

    @Test
    fun `only play starts a radio that is closed`() {
        fun meant(job: Job, wantsSound: Boolean?) = isMeant(job, wantsSound, Way.MEDIA_BUTTON, isHeard = false, inUse = false, othersPlay = false)
        assertTrue(meant(Job.PAUSE, null))
        assertTrue(meant(Job.PAUSE, true))
        assertFalse("a head unit may say this when it goes to sleep", meant(Job.PAUSE, false))
        assertFalse("this may be meant for the FM radio", meant(Job.NEXT, null))
        assertTrue(meant(Job.OPEN, null))
    }
}
