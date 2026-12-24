package me.ri3d.welle.system

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_F5
import android.view.KeyEvent.KEYCODE_HEADSETHOOK
import android.view.KeyEvent.KEYCODE_HOME
import android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
import android.view.KeyEvent.KEYCODE_MEDIA_REWIND
import android.view.KeyEvent.KEYCODE_MEDIA_STOP
import android.view.KeyEvent.KEYCODE_SEARCH
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import me.ri3d.welle.data.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AssignmentTest {
    private val start = Assignment.read("", swapped = false)

    /** What is left after Welle was closed and started again. */
    private fun Assignment.again(swapped: Boolean = false) = Assignment.read(toString(), swapped)

    @Test
    fun `at the start the media keys have their usual jobs and the others none`() {
        assertEquals(KEYCODE_MEDIA_NEXT, start.keyFor(Job.NEXT))
        assertEquals(KEYCODE_MEDIA_PREVIOUS, start.keyFor(Job.PREVIOUS))
        assertEquals(KEYCODE_MEDIA_PLAY_PAUSE, start.keyFor(Job.PAUSE))
        for (job in listOf(Job.BACK, Job.KEEP, Job.OPEN)) assertNull(start.keyFor(job))
        for (key in listOf(KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_FAST_FORWARD)) assertEquals(Job.NEXT, start.jobOf(key))
        for (key in listOf(KEYCODE_MEDIA_PREVIOUS, KEYCODE_MEDIA_REWIND)) assertEquals(Job.PREVIOUS, start.jobOf(key))
        for (key in listOf(KEYCODE_MEDIA_PLAY_PAUSE, KEYCODE_MEDIA_PLAY, KEYCODE_MEDIA_PAUSE, KEYCODE_MEDIA_STOP, KEYCODE_HEADSETHOOK)) {
            assertEquals(Job.PAUSE, start.jobOf(key))
        }
        assertNull(start.jobOf(KEYCODE_F5))
    }

    @Test
    fun `a job can have another button, and the media key goes on working`() {
        val now = start.with(Job.NEXT, KEYCODE_F5).again()
        assertEquals(KEYCODE_F5, now.keyFor(Job.NEXT))
        assertEquals(Job.NEXT, now.jobOf(KEYCODE_F5))
        assertEquals(Job.NEXT, now.jobOf(KEYCODE_MEDIA_NEXT))
    }

    @Test
    fun `one button does one job`() {
        val now = start.with(Job.KEEP, KEYCODE_F5).with(Job.OPEN, KEYCODE_F5).again()
        assertNull(now.keyFor(Job.KEEP))
        assertEquals(Job.OPEN, now.jobOf(KEYCODE_F5))
    }

    @Test
    fun `a media key can get another job`() {
        val now = start.with(Job.KEEP, KEYCODE_MEDIA_NEXT).again()
        assertEquals(Job.KEEP, now.jobOf(KEYCODE_MEDIA_NEXT))
        assertNull(now.keyFor(Job.NEXT))
        assertEquals("the other one of this kind still does it", Job.NEXT, now.jobOf(KEYCODE_MEDIA_FAST_FORWARD))
    }

    @Test
    fun `a button that was taken away stays away`() {
        val now = start.with(Job.PAUSE, null).again()
        assertNull(now.keyFor(Job.PAUSE))
        assertEquals("the media keys always work", Job.PAUSE, now.jobOf(KEYCODE_MEDIA_PLAY_PAUSE))
        for (job in Job.entries) assertNull(Job.entries.fold(start) { all, one -> all.with(one, null) }.again().keyFor(job))
    }

    @Test
    fun `next and previous change places`() {
        val now = start.again(swapped = true)
        assertEquals(Job.PREVIOUS, now.jobOf(KEYCODE_MEDIA_NEXT))
        assertEquals(Job.NEXT, now.jobOf(KEYCODE_MEDIA_REWIND))
        assertEquals(Job.PAUSE, now.jobOf(KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals("what is shown is what works", KEYCODE_MEDIA_PREVIOUS, now.keyFor(Job.NEXT))
    }

    @Test
    fun `a button that is assigned while they are swapped does what it was assigned to`() {
        val now = start.again(swapped = true).with(Job.NEXT, KEYCODE_F5).again(swapped = true)
        assertEquals(Job.NEXT, now.jobOf(KEYCODE_F5))
        assertEquals(KEYCODE_F5, now.keyFor(Job.NEXT))
        assertEquals(KEYCODE_MEDIA_NEXT, now.keyFor(Job.PREVIOUS))
    }

    @Test
    fun `a damaged text gives what was there at the start`() {
        for (text in listOf("", "x", "1,2,x", ",,,", "87;88")) assertEquals(text, start.toString(), Assignment.read(text, false).toString())
    }

    @Test
    fun `a text from elsewhere cannot assign what must keep its meaning, nor one button twice`() {
        val now = Assignment.read("$KEYCODE_HOME,$KEYCODE_BACK,$KEYCODE_VOLUME_UP,$KEYCODE_DPAD_CENTER,$KEYCODE_SEARCH,$KEYCODE_SEARCH", false)
        for (job in Job.entries - Job.KEEP) assertNull(now.keyFor(job))
        assertEquals(KEYCODE_SEARCH, now.keyFor(Job.KEEP))
    }
}
