package me.ri3d.welle.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanLayoutTest {
    private class Window(val width: Int, val height: Int) {
        val shape = Shape.of(width, height)
        private val scale = if (shape == Shape.COMPACT) Shape.scale(width, height, 480f, 760f) else Shape.scale(width, height, 720f, 1150f)
        val w = width / scale
        val h = height / scale
        val layout = ScanLayout(shape, w, h)
        override fun toString() = "$width x $height, $shape"
    }

    /** Every landscape window from a small display to a large tablet. */
    private fun windows() = sequence {
        for (width in 640..2880 step 40) for (height in 400..1600 step 20) if (width >= height * 1.2) yield(Window(width, height))
    }

    private fun ScanLayout.left() = mapOf("title" to head, "home" to home, "words" to words.area, "dial" to dial, "main button" to radio.keys.area)
    private fun ScanLayout.right() = mapOf("heading" to heading, "count" to count, "list" to list) + modes.mapIndexed { i, area -> "mode $i" to area }
    private fun ScanLayout.questionLeft() = mapOf("clock" to radio.header, "words" to question.area, "main button" to radio.keys.area)
    private fun ScanLayout.questionRight() = mapOf("heading" to heading) + choices.mapIndexed { i, area -> "choice $i" to area }

    private fun overlap(a: Area, b: Area) =
        minOf(a.right, b.right) - maxOf(a.x, b.x) > .5f && minOf(a.bottom, b.bottom) - maxOf(a.y, b.y) > .5f

    @Test
    fun `the words stay on the sky and the choices beside it, and nothing lies on something else`() {
        for (window in windows()) for ((left, right) in window.layout.run { listOf(left() to right(), questionLeft() to questionRight()) }) {
            val sky = window.layout.radio.sky
            for ((name, area) in left) {
                assertTrue("$name leaves the sky: $area in $sky ($window)", area.x >= 0 && area.y >= 0 && area.right <= sky.right + .5f && area.bottom <= window.h + .5f)
            }
            for ((name, area) in right) {
                assertTrue("$name leaves its column: $area ($window)", area.x >= sky.right && area.y >= 0 && area.right <= window.w + .5f && area.bottom <= window.h + .5f)
            }
            for (parts in listOf(left.toList(), right.toList())) for (i in parts.indices) for (j in i + 1 until parts.size) {
                assertTrue("${parts[i]} lies on ${parts[j]} ($window)", !overlap(parts[i].second, parts[j].second))
            }
        }
    }

    @Test
    fun `even with four lines of text the words are clearly larger than it`() {
        for (window in windows()) for (block in window.layout.run { listOf(words, question) }) {
            val left = (block.area.h - 4 * block.line - block.gap) / 1.04f
            assertTrue("only $left for the words over a text of ${block.text} ($window)", left >= block.text * 1.8f)
        }
    }

    @Test
    fun `buttons and choices are large enough for a finger`() {
        for (window in windows()) {
            // A finger needs about 9 mm. On a display of 7 inches that is a tenth of its height, or a bit less of its width.
            val least = minOf(window.h * .1f, window.w * .072f)
            val layout = window.layout
            val main = layout.radio.keys.area.run { copy(w = layout.beside.x - layout.radio.keys.gap - x) }
            for ((name, area) in mapOf("title" to layout.head, "home" to layout.home, "beside" to layout.beside, "main button" to main) + layout.right().filterKeys { it.startsWith("mode") } + layout.questionRight().filterKeys { it.startsWith("choice") }) {
                assertTrue("$name is only ${area.w} x ${area.h}, needs $least ($window)", minOf(area.w, area.h) >= least - .01f)
            }
            assertTrue("the main button is hardly larger than the one beside it ($window)", main.w > 1.8f * layout.beside.w)
        }
    }

    @Test
    fun `what a card says fits into it`() {
        for (window in windows()) window.layout.run {
            assertTrue("mode ($window)", mode.high >= mode.titleLine + (if (window.shape == Shape.COMPACT) 1 else 2) * mode.noteLine + 8)
            assertTrue("choice ($window)", choice.high >= choice.titleLine + 2 * choice.noteLine + 8)
            assertTrue("station ($window)", found.high >= found.tile + 8)
            assertTrue("the list shows only ${(list.h - found.foot) / (found.high + found.rowGap)} rows ($window)", list.h - found.foot >= 4 * (found.high + found.rowGap))
        }
    }

    @Test
    fun `1920 x 720 is as the design has it`() {
        val layout = ScanLayout(Shape.WIDE, 1920f, 720f)
        assertEquals(Area(56f, 24f, 931f, 72f), layout.head)
        assertEquals(Area(1003f, 28f, 181f, 114f), layout.home)
        assertEquals(416f, layout.words.area.bottom)
        assertEquals(Area(56f, 460f, 1128f, 58f), layout.dial)
        assertEquals(Area(908f, 556f, 276f, 132f), layout.beside)
        assertEquals(Area(56f, 150f, 1128f, 330f), layout.question.area)
        assertEquals(listOf(86f, 86f, 86f), layout.modes.map { it.y })
        assertEquals(Area(1296f, 266f, 568f, 454f), layout.list)
        assertEquals(listOf(Area(1296f, 86f, 568f, 132f), Area(1296f, 232f, 568f, 132f)), layout.choices)
    }
}
