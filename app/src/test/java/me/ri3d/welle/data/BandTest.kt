package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BandTest {
    @Test
    fun `the dial goes from 5A to 13F`() {
        assertEquals(38, Band.dial.size)
        assertEquals("5A", Band.dial.first().first)
        assertEquals("13F", Band.dial.last().first)
        assertEquals(41, Band.channels.size)
        assertEquals(Band.channels.map { it.second }.sorted(), Band.channels.map { it.second })
    }

    @Test
    fun `channels are found by frequency, also when it is a little off`() {
        assertEquals("7D", Band.channel(194064))
        assertEquals("7D", Band.channel(194070))
        assertEquals("10N", Band.channel(210096))
        assertEquals("", Band.channel(100000))
    }

    @Test
    fun `channels between the regular ones stand beside them on the dial`() {
        assertEquals(Band.place(209936), Band.place(210096))
        assertEquals(0, Band.place(174928))
        assertEquals(37, Band.place(239200))
        assertEquals(-1, Band.place(0))
    }

    @Test
    fun `frequencies always have three places after the point`() {
        assertEquals("194.064", Band.mhz(194064))
        assertEquals("202.928", Band.mhz(202928))
        assertEquals("239.200", Band.mhz(239200))
    }
}
