package me.ri3d.welle.screen

import me.ri3d.welle.data.Library
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationPlaceGridTest {
    /** The width of the presets on displays of 1920, 1280 and 800 pixels, and in the dialog. */
    private val widths = listOf(1408f, 928f, 848f, 1556f)

    @Test
    fun `the design has three rows of six`() {
        val grid = StationPlaceGrid(6, 18, 1408f)
        assertEquals(3, grid.rows)
        assertEquals(224.67f, grid.wide, .01f)
        assertEquals(1408f - grid.wide, grid.x(17), .01f)
        assertEquals(2 * (178f + 12f), grid.y(17, 178f), .01f)
        assertEquals(558f, grid.tall(178f), .01f)
    }

    @Test
    fun `places never get narrow and never leave the width`() {
        for (width in widths) for (layout in PresetLayout.entries) for (pages in 1..5) {
            val grid = StationPlaceGrid(layout.perPage, layout.perPage * pages, width)
            assertTrue("$layout at $width: ${grid.wide}", grid.wide >= 160)
            for (place in 0 until grid.count) assertTrue(grid.x(place) + grid.wide <= width + .01f)
        }
    }

    @Test
    fun `a row is a page or an even part of it`() {
        for (width in widths) for (layout in PresetLayout.entries) {
            val inRow = (0 until layout.perPage).count { StationPlaceGrid(layout.perPage, layout.perPage, width).y(it, 100f) == 0f }
            assertEquals("$layout at $width", 0, layout.perPage % inRow)
        }
    }

    @Test
    fun `presets behind the last page are still shown`() {
        val prefs = Prefs(Prefs.Memory())
        val library = Library(null)
        assertEquals(prefs.slots, StationPlaceGrid.count(prefs, library))
        val station = Station("dab:1", "Fritz", Source.DAB).also(library::add)
        library.setPreset(3, station.id)
        assertEquals(prefs.slots, StationPlaceGrid.count(prefs, library))
        library.setPreset(41, station.id)
        assertEquals(42, StationPlaceGrid.count(prefs, library))
    }

    @Test
    fun `tiles make room as the library will move the presets`() {
        val library = Library(null)
        val stations = List(8) { Station("dab:$it", "Station $it", Source.DAB).also(library::add) }
        for (from in stations.indices) for (to in stations.indices) {
            stations.forEachIndexed { i, station -> library.setPreset(i, station.id) }
            library.movePreset(from, to)
            for (i in stations.indices) assertEquals("$i from $from to $to", stations[i].id, library.presets[StationPlaceGrid.after(i, from, to)])
        }
    }
}
