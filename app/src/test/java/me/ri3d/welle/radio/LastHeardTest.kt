package me.ri3d.welle.radio

import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Spot
import me.ri3d.welle.radio.Bench.Companion.BERLIN
import me.ri3d.welle.radio.Bench.Companion.BRANDENBURG
import me.ri3d.welle.radio.Bench.Companion.GERMANY
import me.ri3d.welle.radio.Bench.Companion.HERE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastHeardTest {
    private val prefs = Prefs(Prefs.Memory())
    private val heard = LastHeard(prefs)
    private val both = Bench.dab("Both", 1, BERLIN, BRANDENBURG)
    private val three = Bench.dab("Three", 2, HERE, BERLIN, BRANDENBURG)

    @Test
    fun `without any experience the first frequency is the best guess`() {
        assertEquals(BERLIN, heard.spot(both))
        assertEquals(HERE, heard.spot(three))
        assertNull(heard.spot(Bench.dab("None", 3)))
    }

    @Test
    fun `what one station teaches helps the others`() {
        heard.remember(BRANDENBURG, isBest = true)
        assertEquals(BRANDENBURG, heard.spot(both))
        assertEquals(BRANDENBURG, heard.spot(three))
        assertEquals(GERMANY, heard.spot(Bench.dab("Elsewhere", 4, GERMANY)))
        heard.remember(BERLIN, isBest = true)
        assertEquals(BERLIN, heard.spot(both))
        assertEquals(BERLIN, heard.spot(three))
    }

    @Test
    fun `a weak signal does not push out a better one`() {
        heard.remember(BRANDENBURG, isBest = true)
        heard.remember(BERLIN, isBest = false)
        assertEquals(BRANDENBURG, heard.spot(both))
        assertEquals("better than one that was never heard", BERLIN, heard.spot(Bench.dab("Other", 5, HERE, BERLIN)))
        heard.remember(BERLIN, isBest = false)
        assertEquals(BRANDENBURG, heard.spot(both))
    }

    @Test
    fun `the next start knows it, too`() {
        heard.remember(BERLIN, isBest = true)
        heard.remember(BRANDENBURG, isBest = true)
        assertEquals("211648 194064", prefs.heardLately)
        assertEquals(BRANDENBURG, LastHeard(prefs).spot(three))
        prefs.heardLately = "what  is 7 this"
        assertEquals(HERE, LastHeard(prefs).spot(three))
    }

    @Test
    fun `the oldest are forgotten`() {
        for (khz in 1..20) heard.remember(Spot(khz, 0, ""), isBest = true)
        assertEquals("20 19 18 17 16 15 14 13", prefs.heardLately)
        heard.remember(Spot(99, 0, ""), isBest = false)
        assertEquals("20 19 18 17 16 15 14 99", prefs.heardLately)
    }
}
