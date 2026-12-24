package me.ri3d.welle.system

import org.junit.Assert.assertEquals
import org.junit.Test

class SeldomTest {
    private val loop = HandLoop()
    private var wanted = 0
    private val told = ArrayList<Int>()
    private val tell = Seldom(loop, 500) { told += wanted }

    private fun want() {
        wanted++
        tell()
    }

    @Test
    fun `the first wish is granted at once, later ones together`() {
        want()
        repeat(9) {
            want()
            loop.pass(100)
        }
        assertEquals(listOf(1, 6), told)
        loop.pass(500)
        assertEquals("the last one counts", listOf(1, 6, 10), told)
        loop.pass(5_000)
        want()
        assertEquals(listOf(1, 6, 10, 11), told)
    }
}
