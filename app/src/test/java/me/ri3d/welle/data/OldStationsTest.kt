package me.ri3d.welle.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OldStationsTest {
    private fun library(json: String) = Library(null).apply { read(OldStations.read(json)!!) }

    @Test
    fun keepsStationsAndPresets() {
        val url = "http://ice1.somafm.com/groovesalad-128-mp3"
        val library = library(
            """
            {"v": 3,
             "dab": [
              {"id": "dab:d3a3", "name": "Radio Eins ", "sid": 54179, "ecc": 224, "scids": 0, "plus": true, "br": 72, "missing": false,
               "locs": [{"eid": 4283, "khz": 194064, "ens": "rbb"}, {"eid": 4284, "khz": 227360, "ens": "Berlin"}]},
              {"id": "dab:c221", "name": "BBC Radio 1", "sid": 49697, "ecc": 225, "plus": false, "br": 128, "missing": true,
               "locs": [{"eid": 52776, "khz": 225648, "ens": "BBC National DAB"}]}],
             "web": [{"id": "web:0123456789ab", "name": "Groove Salad", "url": "$url", "logo": "http://somafm.com/logo.png"}],
             "presets": ["web:0123456789ab", null, "dab:c221", "dab:gone", "dab:d3a3"${", null".repeat(55)}]}
            """,
        )
        val eins = library["dab:d3a3"]!!
        assertEquals(
            Station("dab:d3a3", "Radio Eins", Source.DAB, 54179, 224, 0, true, 72, listOf(Spot(194064, 4283, "rbb"), Spot(227360, 4284, "Berlin"))),
            eins,
        )
        assertFalse(library["dab:c221"]!!.plus)
        assertTrue(library["dab:c221"]!!.missing)
        val salad = library[Station.webId(url)]!!
        assertEquals(Station.web("Groove Salad", url, "http://somafm.com/logo.png"), salad)
        assertEquals(listOf(salad.id, null, "dab:c221", null, "dab:d3a3", null), library.presets.take(6))
        assertEquals(3, library.stations.size)
    }

    @Test
    fun forgivesWhatIsMissing() {
        val library = library(
            """{"dab": [{"id": "dab:d210", "name": null, "locs": [{"khz": 178352}, {"eid": 1}, 7]}, {"name": "No id", "locs": [{"khz": 178352}]}, {"id": "dab:d211"},
                null, "x", {"id": "dab:e0d1100b", "name": "Long", "locs": [{"khz": 178352}]}], "web": [{"url": "http://a.b/c", "name": null, "logo": null}, {"name": "No address"}, {"url": null}]}""",
        )
        assertEquals(Station("dab:d210", "D210", Source.DAB, sid = 0xD210, spots = listOf(Spot(178352, 0, ""))), library["dab:d210"])
        assertEquals(Station.web("http://a.b/c", "http://a.b/c", ""), library[Station.webId("http://a.b/c")])
        assertEquals("Long", library["dab:e0d1100b"]!!.name)
        assertEquals("what cannot be tuned stays out", 3, library.stations.size)
        assertEquals(60, library.presets.size)
    }

    @Test
    fun aStationHasOnePlaceOnly() {
        val dab = """{"id": "dab:d210", "name": "A", "sid": 53776, "locs": [{"khz": 178352}]}"""
        val library = library("""{"dab": [$dab, $dab], "web": 5, "presets": ["dab:d210", "dab:d210", 3, null]}""")
        assertEquals(1, library.stations.size)
        assertEquals(listOf("dab:d210", null, null, null), library.presets.take(4))
    }

    @Test
    fun saysWhenThereIsNothing() {
        for (text in listOf("", "null", "[]", "{}", "{\"dab\": []}", "{\"dab\": [{}], \"web\": [{}]}", "{\"dab\": [", "[".repeat(50_000))) {
            assertNull(text.take(20), OldStations.read(text))
        }
    }
}
