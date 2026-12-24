package me.ri3d.welle.screen

import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.data.ScanMode

/** A few large words and the text under them; both stand at the bottom of their [area]. */
class WordsBlock(
    val area: Area,
    /** The largest size of the words. */
    val size: Float,
    /** The width that a letter counts at least, as a part of the size. */
    val letter: Float,
    val text: Float, val line: Float, val gap: Float,
)

/** A card that stands for one of several choices. The distance from the edge, [pad], includes the border. */
class ChoiceStyle(
    val high: Float, val radius: Float, val pad: Float,
    val title: Float, val titleLine: Float, val note: Float, val noteLine: Float,
    val icon: Float = 0f, val iconGap: Float = 0f,
)

/** The list of the stations a scan found. */
class FoundStyle(
    val columns: Int, val gap: Float, val rowGap: Float,
    val high: Float, val radius: Float, val pad: Float,
    val tile: Float, val tileRadius: Float, val letters: Float, val tileGap: Float,
    val name: Float,
    /** Free space after the last station. */
    val foot: Float,
)

/**
 * Where everything is on the scan screen and on the questions after it, for one shape of window. The
 * sky, the clock and the buttons under the words are where the [radio] has them. All sizes are units.
 */
class ScanLayout(private val shape: Shape, w: Float, h: Float) {
    val radio = RadioLayout.of(shape, w, h, PresetLayout.NONE, pages = 1)

    private val keys = radio.keys.area

    /** The button beside the main one. */
    val beside = maxOf(pick(220f, 190f, 120f), keys.w * pick(276f / 1128, .3f, .29f)).let { Area(keys.right - it, keys.y, it, keys.h) }
    val besideText = pick(34f, 30f, 21f)

    val home = pick(181f, 129f, 76f).let { Area(keys.right - it, radio.nav.area.y, it, radio.nav.area.h) }

    /** The arrow with the title of the screen. It has no plate, so it can be as high as a finger needs it. */
    val head = maxOf(h / 10, 52f).let { Area(keys.x, pick(60f, 54f, 38f) - it / 2, home.x - keys.x - 16, it) }
    val headText = pick(36f, 34f, 24f)

    val dial = pick(96f, 96f, 66f).let { Area(keys.x, keys.y - it, keys.w, pick(58f, 58f, 46f)) }
    val dialScale = pick(1f, 1f, .8f)

    /** How far the scan is and what came of it. */
    val words = pick(
        WordsBlock(over(home.bottom + 4, dial.y - 44), 150f, .52f, 32f, 41f, 6f),
        WordsBlock(over(home.bottom + 4, dial.y - 44), 150f, .52f, 30f, 38f, 5f),
        WordsBlock(over(home.bottom + 4, dial.y - 10), 84f, .52f, 20f, 26f, 2f),
    )

    /** The largest size of the percentage while the scan runs. */
    val counter = pick(210f, 190f, 124f)

    /** The questions have no dial, so their words stand lower and the text is larger. */
    val question = pick(
        WordsBlock(over(150f, keys.y - 76), 124f, 0f, 34f, 45f, 12f),
        WordsBlock(over(140f, keys.y - 66), 124f, 0f, 32f, 42f, 11f),
        WordsBlock(over(76f, keys.y - 30), 84f, 0f, 21f, 28f, 6f),
    )

    // The column on the right

    private val column = radio.nav.area
    private val gap = pick(14f, 12f, 7f)
    val headingText = pick(23f, 22f, 16f)
    val hintText = pick(26f, 24f, 18f)
    val hintLine = hintText * 34 / 26

    val heading = Area(column.x, pick(40f, 28f, 14f), column.w, pick(32f, 30f, 22f))

    /** What the scan does with the list. */
    val mode = pick(
        ChoiceStyle(120f, 22f, 18f, 25f, 32f, 21f, 26f),
        ChoiceStyle(112f, 20f, 13f, 22f, 28f, 18f, 23f),
        ChoiceStyle(h * 50 / 480, 14f, 14f, 17f, 21f, 14f, 18f),
    )

    /** Side by side, or one below the other where the column is too narrow for that. */
    val modes: List<Area> = ScanMode.entries.indices.map { i ->
        val between = pick(12f, 8f, 6f)
        val top = heading.bottom + gap
        val each = (column.w + between) / ScanMode.entries.size - between
        if (shape == Shape.COMPACT) Area(column.x, top + i * (mode.high + between), column.w, mode.high)
        else Area(column.x + i * (each + between), top, each, mode.high)
    }

    /** The number of the stations, over their list. */
    val count = heading.copy(y = modes.last().bottom + gap)

    /** Reaches down to the edge of the window, so that one sees that a long list goes on. */
    val list = (count.bottom + gap).let { Area(column.x, it, column.w, h - it) }
    val found = pick(
        FoundStyle(2, 12f, 10f, 60f, 16f, 8f, 44f, 12f, 21f, 12f, 23f, 32f),
        FoundStyle(1, 0f, 8f, 60f, 16f, 8f, 44f, 12f, 21f, 12f, 23f, 32f),
        FoundStyle(1, 0f, 6f, 44f, 12f, 5f, 34f, 10f, 16f, 9f, 18f, 20f),
    )

    /** What happens on the screen when Welle starts with the car. */
    val choice = pick(
        ChoiceStyle(132f, 22f, 30f, 32f, 40f, 24f, 31f, 40f, 24f),
        ChoiceStyle(124f, 22f, 22f, 27f, 34f, 20f, 26f, 36f, 18f),
        ChoiceStyle(84f, 16f, 16f, 19f, 24f, 14f, 18f, 27f, 12f),
    )
    val choices = List(2) { Area(column.x, heading.bottom + gap + it * (choice.high + gap), column.w, choice.high) }

    private fun over(top: Float, bottom: Float) = Area(keys.x, top, keys.w, bottom - top)

    private fun <T> pick(wide: T, square: T, compact: T): T = when (shape) {
        Shape.WIDE -> wide
        Shape.SQUARE -> square
        Shape.COMPACT -> compact
    }
}
