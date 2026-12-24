package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class StationTest {
    @Test
    fun `ids stay the same and differ by address`() {
        assertEquals("dab:d332", Station.dabId(0xD332))
        assertEquals("dab:e0d01234", Station.dabId(0xE0D01234.toInt()))
        assertEquals(Station.webId("http://a.example/x"), Station.webId("http://a.example/x"))
        assertNotEquals(Station.webId("http://a.example/x"), Station.webId("http://a.example/y"))
        assertEquals(16, Station.webId("").length)
    }

    @Test
    fun `accents and capitals do not count when searching`() {
        assertEquals("radio cote d'azur", Station.plain("Radio Côte d'Azur"))
        assertEquals("ostseewelle hit-radio", Station.plain("OSTSEEWELLE Hit-Radio"))
        assertEquals("jazz fm o", Station.plain("Jazz FM Ö"))
    }
}
