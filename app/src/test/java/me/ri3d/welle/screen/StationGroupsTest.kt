package me.ri3d.welle.screen

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import me.ri3d.welle.ui.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StationGroupsTest {
    private val berlin = Spot(194064, 1, "rbb Berlin")
    private val country = Spot(178352, 2, "DR Deutschland")
    private val library = Library(null)
    private val groups = StationGroups(library, "Web radio")

    private fun dab(name: String, vararg spots: Spot) = Station("dab:$name", name, Source.DAB, spots = spots.toList()).also(library::add)
    private fun web(name: String) = Station.web(name, "https://example.org/$name").also(library::add)

    private val nova = dab("Dlf Nova", country)
    private val fritz = dab("Fritz", berlin)
    private val kultur = dab("Dlf Kultur", country, berlin)
    private val fip = web("FIP")
    private val radio = web("Ö1 Österreich")

    private fun names(stations: List<Station>) = stations.map { it.name }

    @Test
    fun `every group has its stations from A to Z`() {
        assertEquals(listOf("Dlf Kultur", "Dlf Nova", "FIP", "Fritz", "Ö1 Österreich"), names(groups.of(Group.All)))
        assertEquals(listOf("Dlf Kultur", "Dlf Nova", "Fritz"), names(groups.of(Group.Dab)))
        assertEquals(listOf("FIP", "Ö1 Österreich"), names(groups.of(Group.Web)))
        assertEquals(listOf("Dlf Kultur", "Fritz"), names(groups.of(Group.Ensemble(1))))
        assertTrue(groups.of(Group.Ensemble(3)).isEmpty())
    }

    @Test
    fun `presets keep their order and leave out free places`() {
        library.setPreset(7, nova.id)
        library.setPreset(2, radio.id)
        library.setPreset(30, fritz.id)
        assertEquals(listOf(radio, nova, fritz), groups.of(Group.Presets))
    }

    @Test
    fun `ensembles start with the lowest frequency`() {
        assertEquals(listOf("DR Deutschland" to 178352, "rbb Berlin" to 194064), groups.ensembles().map { it.name to it.khz })
    }

    @Test
    fun `an ensemble without a name is called after its channel`() {
        val library = Library(null)
        library.add(Station("dab:1", "Test", Source.DAB, spots = listOf(Spot(174928, 9, ""))))
        assertEquals(listOf("5A"), StationGroups(library, "").ensembles().map { it.name })
    }

    @Test
    fun `the search does not mind capitals, accents and the order of words`() {
        assertEquals(listOf(kultur, nova), groups.find("DLF"))
        assertEquals(listOf(kultur), groups.find("kul dlf"))
        assertEquals(listOf(radio), groups.find("osterreich"))
        assertEquals(listOf(radio), groups.find("ÖSTER"))
        assertTrue(groups.find("dlf fip").isEmpty())
    }

    @Test
    fun `the search knows the ensembles and web radio`() {
        assertEquals(listOf(kultur, fritz), groups.find("rbb"))
        assertEquals(listOf(kultur), groups.find("rbb deutschland"))
        assertEquals(listOf(fip, radio), groups.find("web"))
        assertEquals(listOf(fip), groups.find("fip radio"))
    }

    @Test
    fun `the search follows a station that is renamed`() {
        assertEquals(listOf(fip), groups.find("fip"))
        val renamed = fip.copy(name = "Paris")
        library.add(renamed)
        assertTrue(groups.find("fip").isEmpty())
        assertEquals(listOf(renamed), groups.find("paris"))
    }

    @Test
    fun `two objects can stand for the same ensemble`() {
        assertTrue(Group.Ensemble(1).isSame(Group.Ensemble(1)))
        assertFalse(Group.Ensemble(1).isSame(Group.Ensemble(2)))
        assertTrue(Group.Web.isSame(Group.Web))
        assertFalse(Group.Web.isSame(Group.Dab))
        assertFalse(Group.Ensemble(1).isSame(null))
    }
}
