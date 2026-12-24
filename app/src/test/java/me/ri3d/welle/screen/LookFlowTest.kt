package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The names of the colours in the question about a new theme. */
class LookFlowTest {
    private fun check(widths: List<Float>, width: Float): List<Area> {
        val places = ThemeFlow.places(widths, width, 40f)
        assertEquals(widths.size, places.size)
        for ((i, place) in places.withIndex()) {
            assertTrue("$place is outside", place.x >= 0 && place.right <= width + .1f)
            for (other in places.drop(i + 1)) {
                assertTrue("$place and $other overlap", place.right <= other.x || other.right <= place.x || place.bottom <= other.y || other.bottom <= place.y)
            }
        }
        assertEquals(places.last().bottom, ThemeFlow.high(places), 0f)
        return places
    }

    @Test
    fun `short names stand in one line`() {
        val places = check(listOf(84f, 122f, 127f, 109f), 616f)
        assertEquals(listOf(0f, 108f, 254f, 405f), places.map { it.x })
        assertEquals(40f, ThemeFlow.high(places), 0f)
    }

    @Test
    fun `names that do not fit go into the next line`() {
        val places = check(List(5) { 200f }, 616f)
        assertEquals(listOf(0f, 0f, 54f, 54f, 108f), places.map { it.y })
    }

    @Test
    fun `very long names do not take a line for themselves`() {
        val places = check(List(8) { 900f }, 400f)
        assertEquals(4, places.map { it.y }.distinct().size)
        check(List(12) { 900f }, 400f).let { many -> assertEquals(4, many.map { it.y }.distinct().size) }
    }

    @Test
    fun `one set is enough`() {
        assertEquals(1, check(listOf(300f), 300f).size)
    }
}
