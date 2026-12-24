package me.ri3d.welle.screen

import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Overlay
import me.ri3d.welle.data.Prefs
import org.junit.Assert.assertEquals
import org.junit.Test

class PageOverlayTest {
    /** Waits until the test says that the time has come. */
    private class Clock : Loop {
        private val waiting = ArrayList<() -> Unit>()
        override val now = 0L
        override fun post(action: () -> Unit) = action()
        override fun later(ms: Long, action: () -> Unit): () -> Unit {
            waiting += action
            return { waiting -= action }
        }

        fun ring() = waiting.toList().also { waiting.clear() }.forEach { it() }
    }

    private val prefs = Prefs(Prefs.Memory(emptyMap()))
    private val clock = Clock()
    private var isAllowed = false
    private var hasPage = true
    private var asked = 0
    private val refusals = ArrayList<Boolean>()

    private val overlay = LayoutPageOverlay(prefs, clock, { isAllowed }, ask = {
        asked++
        hasPage
    }, refused = { hadPage -> refusals += hadPage })

    private fun expect(value: Overlay, asked: Int, vararg refusals: Boolean) {
        assertEquals(value, prefs.overlay)
        assertEquals(asked, this.asked)
        assertEquals(refusals.toList(), this.refusals)
    }

    @Test
    fun asksForNothingThatIsAllowed() {
        isAllowed = true
        overlay.choose(Overlay.ALWAYS)
        overlay.check()
        clock.ring()
        expect(Overlay.ALWAYS, asked = 0)
    }

    @Test
    fun offNeedsNoPermission() {
        overlay.choose(Overlay.OFF)
        overlay.check()
        clock.ring()
        expect(Overlay.OFF, asked = 0)
    }

    @Test
    fun staysWhenItWasAllowed() {
        overlay.choose(Overlay.SHORT)
        isAllowed = true
        overlay.check()
        clock.ring()
        expect(Overlay.SHORT, asked = 1)
    }

    @Test
    fun staysWhenTheSystemKnowsLate() {
        overlay.choose(Overlay.SHORT)
        overlay.check()
        isAllowed = true
        clock.ring()
        expect(Overlay.SHORT, asked = 1)
    }

    @Test
    fun isOffAgainWhenItWasNotAllowed() {
        overlay.choose(Overlay.SHORT)
        overlay.check()
        expect(Overlay.SHORT, asked = 1)
        clock.ring()
        expect(Overlay.OFF, asked = 1, true)
    }

    @Test
    fun isOffAtOnceWithoutAPageToAllowIt() {
        hasPage = false
        overlay.choose(Overlay.LONG)
        expect(Overlay.OFF, asked = 1, false)
    }

    @Test
    fun doesNotSpeakUpAfterThePageWasLeft() {
        overlay.choose(Overlay.SHORT)
        overlay.check()
        overlay.stop()
        clock.ring()
        expect(Overlay.SHORT, asked = 1)
    }
}
