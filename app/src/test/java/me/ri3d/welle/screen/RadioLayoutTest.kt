package me.ri3d.welle.screen

import me.ri3d.welle.data.PresetLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioLayoutTest {
    private class Window(val width: Int, val height: Int, val presets: PresetLayout, val pages: Int) {
        val shape = Shape.of(width, height)
        val scale = if (shape == Shape.COMPACT) Shape.scale(width, height, 480f, 760f) else Shape.scale(width, height, 720f, 1150f)
        val w = width / scale
        val h = height / scale
        val layout = RadioLayout.of(shape, w, h, presets, pages)
        override fun toString() = "$width x $height, $shape, $presets, $pages pages"
    }

    /** Every landscape window from a small display to a large tablet, with every choice of presets. */
    private fun windows() = sequence {
        for (width in 640..2880 step 80) for (height in 400..1600 step 40) {
            if (width < height * 1.2) continue
            for (presets in PresetLayout.entries) for (pages in intArrayOf(1, 5)) yield(Window(width, height, presets, pages))
        }
    }

    private fun RadioLayout.parts(): Map<String, Area> = buildMap {
        put("header", header)
        put("keep song and star", Area(corner.area.right - 2 * cornerKey - corner.gap, corner.area.y, 2 * cornerKey + corner.gap, corner.area.h))
        put("dial", dial.area.copy(y = dial.area.y + dialDrop, h = 54 * dial.scale))
        put("keys", this@parts.keys.area)
        put("navigation", nav.area)
        put("picture", picture.area)
        reception?.let { put("reception", it.area) }
        presets?.cards?.forEachIndexed { i, card -> put("preset $i", card) }
    }

    private fun overlap(a: Area, b: Area) =
        minOf(a.right, b.right) - maxOf(a.x, b.x) > .5f && minOf(a.bottom, b.bottom) - maxOf(a.y, b.y) > .5f

    @Test
    fun `everything is inside the window and nothing lies on something else`() {
        for (window in windows()) {
            val parts = window.layout.parts() + if (window.pages > 1) window.layout.presets?.let { mapOf("next page" to it.turn) }.orEmpty() else emptyMap()
            for ((name, area) in parts) {
                assertTrue("$name leaves the window: $area in ${window.w} x ${window.h} ($window)", area.x >= 0 && area.y >= 0 && area.right <= window.w + .5f && area.bottom <= window.h + .5f)
            }
            val list = parts.toList()
            for (i in list.indices) for (j in i + 1 until list.size) {
                assertTrue("${list[i]} lies on ${list[j]} ($window)", !overlap(list[i].second, list[j].second))
            }
        }
    }

    @Test
    fun `the name has room between the clock and the dial`() {
        for (window in windows()) {
            val layout = window.layout
            for ((block, below) in listOf(layout.name to layout.dial.area.y + layout.dialDrop, layout.tallName to layout.keys.area.y)) {
                assertTrue("name reaches into what is below it ($window)", block.area.bottom <= below + .5f)
                assertTrue("name is too low: ${block.area.h} for ${block.size} ($window)", block.area.h >= block.text * 1.3f + block.line)
                assertTrue("name is too narrow: ${block.area.w} ($window)", block.area.w >= 200)
                assertTrue("name does not fit beside the buttons: ${block.beside} ($window)", block.beside >= 100)
                assertTrue("name leaves the sky ($window)", block.area.right <= layout.sky.right + .5f)
            }
        }
    }

    @Test
    fun `buttons are large enough for a finger`() {
        for (window in windows()) {
            // A finger needs about 9 mm. On a display of 7 inches that is a tenth of its height, or a bit less of its width.
            val least = minOf(window.h * .1f, window.w * .072f)
            val layout = window.layout
            val nav = (layout.nav.area.w - 2 * layout.nav.gap) / 3
            val main = layout.keys.area.w - 4 * (layout.keys.side + layout.keys.gap)
            for ((name, size) in listOf(
                "navigation" to minOf(nav, layout.nav.area.h), "corner" to minOf(layout.cornerKey, layout.corner.area.h),
                "previous" to minOf(layout.keys.side, layout.keys.area.h), "main button" to minOf(main, layout.keys.area.h),
            ) + layout.presets?.cards.orEmpty().map { "preset" to minOf(it.w, it.h) }) {
                assertTrue("$name is only $size wide or high, needs $least ($window)", size >= least)
            }
        }
    }

    @Test
    fun `the design has the shapes it was drawn for`() {
        assertEquals(Shape.WIDE, Shape.of(1920, 720))
        assertEquals(Shape.SQUARE, Shape.of(1280, 720))
        assertEquals(Shape.COMPACT, Shape.of(800, 480))
        assertEquals(Shape.SQUARE, Shape.of(1024, 600))
        assertEquals(Shape.WIDE, Shape.of(1280, 480))
        assertEquals(Shape.WIDE, Shape.of(2340, 1080))
        assertEquals(Shape.SQUARE, Shape.of(1024, 768))
    }

    @Test
    fun `with one page the presets take the place of the button for the next`() {
        val one = Window(1920, 720, PresetLayout.SIX, 1).layout.presets!!
        val three = Window(1920, 720, PresetLayout.SIX, 3).layout.presets!!
        assertEquals(1864f, one.cards.last().right, .5f)
        assertEquals(three.turn.x - 12, three.cards.last().right, .5f)
    }
}
