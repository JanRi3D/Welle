package me.ri3d.welle.screen

import me.ri3d.welle.data.PresetLayout

/** A rectangle, in units of the design. */
data class Area(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right get() = x + w
    val bottom get() = y + h
}

/** The three shapes the radio screen has: for wide car radios, for ordinary ones, and for small displays. */
enum class Shape {
    WIDE, SQUARE, COMPACT;

    companion object {
        /** By the size of the window in pixels. */
        fun of(width: Int, height: Int): Shape = when {
            height < 560 && width < height * 2.1f -> COMPACT
            width / scale(width, height, 720f, 1150f) < 1500 -> SQUARE
            else -> WIDE
        }

        /** Pixels per unit, for a design that is [high] units high and needs at least [wide] units of width. */
        fun scale(width: Int, height: Int, high: Float, wide: Float) = minOf(height / high, width / wide)
    }
}

/** The name of the station and the text with it; they stand at the bottom of their [area]. */
class NameBlock(
    val area: Area,
    /** The largest size of the name. */
    val size: Float,
    /** Height for name and text while the name is too long to stand beside the buttons in the corner. */
    val room: Float,
    /** The width beside these buttons. */
    val beside: Float,
    val text: Float,
    val line: Float,
    val lines: Int,
    val gap: Float,
)

/** The dial or the ruler of the last minutes. [scale] applies to heights and line widths. */
class ScaleBlock(val area: Area, val scale: Float, val label: Float, val labelY: Float)

class PlayKeys(
    val area: Area, val gap: Float, val side: Float, val radius: Float,
    val icon: Float, val backIcon: Float,
    val playText: Float, val playIcon: Float, val playGap: Float, val liveText: Float,
    /** The main button keeps its word while the button for live is there. */
    val roomy: Boolean,
)

/** Buttons with an icon above a word. Without a [text] size they only have the icon. */
class IconKeys(val area: Area, val gap: Float, val radius: Float, val text: Float, val line: Float, val icon: Float)

class PictureBlock(val area: Area, val radius: Float, val tile: Float, val tileRadius: Float, val letters: Float)

class ReceptionCard(val area: Area, val radius: Float, val pad: Float, val title: Float, val titleLine: Float, val text: Float, val textLine: Float, val bars: Float)

/** How a preset looks. */
class PresetStyle(
    /** The logo above the name instead of beside it. */
    val stacked: Boolean,
    val radius: Float, val pad: Float, val gap: Float,
    val tile: Float, val tileRadius: Float, val letters: Float,
    /** The largest size of the name, 0 if there is no room for one. */
    val name: Float,
    /** The width a word of the name may take. */
    val room: Float,
    val hint: Float,
)

class PresetBlock(
    val cards: List<Area>,
    val style: PresetStyle,
    /** The button for the next page. */
    val turn: Area, val turnText: Float, val turnIcon: Float,
    /** The strip at the bottom, null when the presets are on the right. */
    val footer: Area?,
)

/** How the questions about presets are set. The distances from the edge include its border. */
class SheetStyle(
    val wide: Float, val top: Float, val side: Float, val bottom: Float,
    val title: Float, val titleLine: Float, val text: Float, val textLine: Float,
    val key: Float, val keyText: Float, val above: Float, val gap: Float,
)

/** Where everything is on the radio screen, for one shape of window and one choice of presets. All sizes are units. */
class RadioLayout(
    val shape: Shape,
    val sky: Area,
    val header: Area, val clock: Float,
    /** Reception and technical details stand beside the clock; otherwise they have a [reception] card. */
    val fullHeader: Boolean,
    /** Keep song and the star, from the right. */
    val corner: IconKeys, val cornerKey: Float,
    val name: NameBlock,
    /** For stations without a dial, which leaves more room. */
    val tallName: NameBlock,
    val dial: ScaleBlock, val dialDrop: Float,
    val ruler: ScaleBlock,
    val keys: PlayKeys,
    val nav: IconKeys,
    val picture: PictureBlock,
    val reception: ReceptionCard?,
    val presets: PresetBlock?,
    val sheet: SheetStyle,
) {
    companion object {
        fun of(shape: Shape, w: Float, h: Float, presets: PresetLayout, pages: Int) = when (shape) {
            Shape.WIDE -> wide(w, h, presets, pages)
            Shape.SQUARE -> square(w, h, presets, pages)
            Shape.COMPACT -> compact(w, h, presets, pages)
        }

        private val SHEET = SheetStyle(820f, 34f, 42f, 42f, 38f, 46f, 26f, 34f, 114f, 27f, 28f, 12f)
        private val SMALL_SHEET = SheetStyle(620f, 28f, 34f, 34f, 30f, 37f, 21f, 27f, 91f, 22f, 22f, 10f)

        /** 1920 × 720: the radio on the left, picture and navigation in a column on the right. */
        private fun wide(w: Float, h: Float, presets: PresetLayout, pages: Int): RadioLayout {
            val more = h - 720
            val sky = w - 680
            val wide = sky - 112
            val right = sky + 56
            // Presets on the right or none at all leave the bottom to the radio.
            val foot = if (presets == PresetLayout.SIDE || presets == PresetLayout.NONE) 0f else 132f
            val keys = h - foot - if (foot > 0) 172 else 164
            val side = maxOf(112f, 176f * wide / 1128)
            val beside = wide - 336
            val dial = when (presets) {
                PresetLayout.SIDE -> 460f
                PresetLayout.NONE -> 452f
                else -> 324f
            } + more
            val dialArea = Area(56f, dial, wide, 78f)
            // With the presets on the right the picture stands beside the name, clear of the buttons in the corner.
            val small = minOf(416f, sky - 436)
            val nameX = 96 + small
            val nameWide = sky - 56 - nameX
            val picture = when (presets) {
                PresetLayout.SIDE -> PictureBlock(Area(56f, 124f, small, 312 + more), 24f, 170f, 41f, 74f)
                PresetLayout.NONE -> PictureBlock(Area(right, 158f, 568f, 392 + more), 24f, 210f, 50f, 92f)
                else -> PictureBlock(Area(right, 158f, 568f, 390 + more), 24f, 210f, 50f, 92f)
            }
            return RadioLayout(
                shape = Shape.WIDE,
                sky = Area(0f, 0f, sky, h - foot),
                header = Area(56f, 28f, sky - 440, 60f), clock = 44f, fullHeader = presets != PresetLayout.NONE,
                corner = IconKeys(Area(sky - 368, 28f, 312f, 114f), 12f, 22f, 23f, 27f, 36f), cornerKey = 150f,
                name = when (presets) {
                    PresetLayout.SIDE -> NameBlock(Area(nameX, 150f, nameWide, 286 + more), 140f, 284 + more, nameWide, 30f, 38f, 3, 6f)
                    PresetLayout.NONE -> NameBlock(Area(56f, 146f, wide, 276 + more), 190f, 276 + more, beside, 40f, 50f, 3, 8f)
                    else -> NameBlock(Area(56f, 84f, wide, 226 + more), 150f, 164 + more, beside, 32f, 40f, 2, 2f)
                },
                tallName = when (presets) {
                    PresetLayout.SIDE -> NameBlock(Area(nameX, 150f, nameWide, 286 + more), 164f, 284 + more, nameWide, 32f, 40f, 3, 6f)
                    PresetLayout.NONE -> NameBlock(Area(56f, 146f, wide, 370 + more), 214f, 370 + more, beside, 44f, 54f, 4, 10f)
                    else -> NameBlock(Area(56f, 104f, wide, 272 + more), 174f, 230 + more, beside, 36f, 44f, 2, 5f)
                },
                dial = ScaleBlock(dialArea, 1f, 20f, 74f), dialDrop = 12f,
                ruler = ScaleBlock(dialArea, 1f, 20f, 73f),
                keys = PlayKeys(Area(56f, keys, wide, 132f), 16f, side, 32f, 48f, 60f, 48f, 52f, 24f, 32f, roomy = wide > 900),
                nav = IconKeys(Area(right, 28f, if (presets == PresetLayout.SIDE && pages > 1) 423f else 568f, 114f), 12f, 22f, if (presets == PresetLayout.SIDE) 24f else 25f, if (presets == PresetLayout.SIDE) 28f else 29f, 36f),
                picture = picture,
                reception = if (presets == PresetLayout.NONE) ReceptionCard(Area(right, 566 + more, 568f, 122f), 22f, 26f, 32f, 39f, 25f, 32f, 40f) else null,
                presets = when (presets) {
                    PresetLayout.NONE -> null
                    PresetLayout.SIDE -> beside(
                        Area(right, 158f, 568f, 530 + more), 3, 12f, Area(right + 435, 28f, 133f, 114f),
                        PresetStyle(true, 20f, 8f, 8f, 58f, 16f, 29f, 23f, 173f, 22f),
                    )
                    PresetLayout.EIGHT -> below(w, h, 132f, 56f, 12f, 114f, 8, pages, STACKED)
                    else -> below(w, h, 132f, 56f, 12f, 114f, presets.perPage, pages) { card ->
                        PresetStyle(false, 22f, 14f, 13f, 68f, 18f, 36f, 30f, card - 28 - 68 - 13 - 3.6f, 25f)
                    }
                },
                sheet = SHEET,
            )
        }

        /** 1280 × 720 and what is near to it. */
        private fun square(w: Float, h: Float, presets: PresetLayout, pages: Int): RadioLayout {
            val more = h - 720
            val sky = w - 480
            val wide = sky - 104
            val right = sky + 32
            val foot = if (presets == PresetLayout.SIDE || presets == PresetLayout.NONE) 0f else 132f
            val keys = h - foot - if (foot > 0) 172 else 164
            val beside = wide - 278
            val dialArea = Area(52f, keys - if (foot > 0) 90 else 100, wide, 77f)
            // With the presets on the right the picture has to stand beside the name.
            val small = if (presets == PresetLayout.SIDE) minOf(260f, wide * .38f) else 0f
            val nameX = 52 + if (small > 0) small + 28 else 0f
            val nameWide = sky - 52 - nameX
            return RadioLayout(
                shape = Shape.SQUARE,
                sky = Area(0f, 0f, sky, h - foot),
                header = Area(52f, 24f, sky - 370, 60f), clock = 42f, fullHeader = presets == PresetLayout.SIDE,
                corner = IconKeys(Area(sky - 310, 24f, 258f, 100f), 10f, 20f, 20f, 24f, 32f), cornerKey = 124f,
                name = when {
                    small > 0 -> NameBlock(Area(nameX, 140f, nameWide, keys - 120 - 140), 130f, keys - 264, nameWide, 28f, 35f, 3, 4f)
                    foot > 0 -> NameBlock(Area(52f, 96f, wide, 212 + more), 150f, 178 + more, beside, 30f, 38f, 2, 2f)
                    else -> NameBlock(Area(52f, 136f, wide, 294 + more), 170f, 290 + more, beside, 36f, 45f, 3, 6f)
                },
                tallName = when {
                    small > 0 -> NameBlock(Area(nameX, 140f, nameWide, keys - 120 - 140), 130f, keys - 264, nameWide, 30f, 37f, 3, 4f)
                    foot > 0 -> NameBlock(Area(52f, 104f, wide, 276 + more), 174f, 250 + more, beside, 32f, 40f, 2, 4f)
                    else -> NameBlock(Area(52f, 136f, wide, 380 + more), 194f, 376 + more, beside, 40f, 50f, 4, 8f)
                },
                dial = ScaleBlock(dialArea, 1f, 19f, 73f), dialDrop = 12f,
                ruler = ScaleBlock(dialArea, 1f, 19f, 72f),
                keys = PlayKeys(Area(52f, keys, wide, 132f), 12f, minOf(112f, (wide - 148) / 4), 30f, 44f, 55f, 42f, 44f, 21f, 28f, roomy = false),
                nav = IconKeys(Area(right, 24f, if (presets == PresetLayout.SIDE && pages > 1) 316f else 408f, 100f), if (presets == PresetLayout.SIDE) 8f else 10f, 20f, if (presets == PresetLayout.SIDE) 19f else 22f, if (presets == PresetLayout.SIDE) 23f else 26f, 32f),
                picture = when {
                    small > 0 -> PictureBlock(Area(52f, keys - 120 - small * .75f, small, small * .75f), 20f, small * .4f, small * .1f, small * .18f)
                    foot > 0 -> PictureBlock(Area(right, 136f, 408f, 286 + more), 22f, 160f, 38f, 70f)
                    else -> PictureBlock(Area(right, 136f, 408f, h - 136 - 32 - 116 - 12), 22f, 170f, 41f, 74f)
                },
                reception = if (small > 0) null else ReceptionCard(
                    Area(right, if (foot > 0) 434 + more else h - 32 - 116, 408f, 116f), 22f, 26f, 30f, 37f, 23f, 30f, 40f,
                ),
                presets = when (presets) {
                    PresetLayout.NONE -> null
                    PresetLayout.SIDE -> beside(
                        Area(right, 136f, 408f, h - 136 - 32), 3, 10f, Area(right + 324, 24f, 84f, 100f),
                        PresetStyle(true, 18f, 4f, 6f, 54f, 14f, 27f, 20f, 123f, 19f), 22f, 24f,
                    )
                    PresetLayout.FOUR -> below(w, h, 132f, 52f, 12f, 100f, 4, pages) { card ->
                        PresetStyle(false, 22f, 12f, 11f, 60f, 16f, 36f, 30f, card - 24 - 60 - 11 - 8, 25f)
                    }
                    else -> below(w, h, 132f, 52f, 12f, 100f, presets.perPage, pages, STACKED)
                },
                sheet = SHEET,
            )
        }

        /** 800 × 480: on small displays letters and buttons need a larger part of the screen. */
        private fun compact(w: Float, h: Float, presets: PresetLayout, pages: Int): RadioLayout {
            val more = h - 480
            val sky = w - 300
            val wide = sky - 56
            val right = sky + 22
            val foot = if (presets == PresetLayout.SIDE || presets == PresetLayout.NONE) 0f else 96f
            val keys = h - foot - if (foot > 0) 110 else 106
            val beside = wide - 172
            val small = if (presets == PresetLayout.SIDE) minOf(160f, wide * .36f) else 0f
            val nameX = 28 + if (small > 0) small + 18 else 0f
            val nameWide = sky - 28 - nameX
            return RadioLayout(
                shape = Shape.COMPACT,
                sky = Area(0f, 0f, sky, h - foot),
                header = Area(28f, 14f, sky - 250, 48f), clock = 27f, fullHeader = false,
                corner = IconKeys(Area(sky - 188, 12f, 160f, 76f), 8f, 16f, 0f, 0f, 32f), cornerKey = 76f,
                name = when {
                    small > 0 -> NameBlock(Area(nameX, 96f, nameWide, keys - 76 - 96), 84f, keys - 176, nameWide, 19f, 24f, 3, 2f)
                    else -> NameBlock(Area(28f, 68f, wide, keys - 76 - 68), 96f, keys - 76 - 94, beside, 20f, 26f, if (foot > 0) 2 else 3, 0f)
                },
                tallName = when {
                    small > 0 -> NameBlock(Area(nameX, 96f, nameWide, keys - 76 - 96), 84f, keys - 176, nameWide, 20f, 25f, 3, 2f)
                    else -> NameBlock(Area(28f, 72f, wide, keys - 26 - 72), 120f, keys - 26 - 94, beside, 22f, 28f, 3, 2f)
                },
                dial = ScaleBlock(Area(28f, keys - 60, wide, 48f), .8f, 0f, 0f), dialDrop = 0f,
                ruler = ScaleBlock(Area(28f, keys - 63, wide, 60f), .74f, 16f, 55f),
                keys = PlayKeys(Area(28f, keys, wide, 84f), 8f, minOf(78f, (wide - 108) / 4), 20f, 32f, 40f, 29f, 32f, 14f, 20f, roomy = false),
                nav = IconKeys(Area(right, 12f, if (presets == PresetLayout.SIDE && pages > 1) 176f else 254f, 76f), if (presets == PresetLayout.SIDE) 5f else 10f, 16f, 0f, 0f, 30f),
                picture = when {
                    small > 0 -> PictureBlock(Area(28f, keys - 76 - small * .75f, small, small * .75f), 14f, small * .42f, small * .1f, small * .19f)
                    foot > 0 -> PictureBlock(Area(right, 98f, 254f, 172 + more), 16f, 104f, 25f, 46f)
                    else -> PictureBlock(Area(right, 98f, 254f, h - 98 - 22 - 76 - 12), 16f, 112f, 27f, 49f)
                },
                reception = if (small > 0) null else ReceptionCard(
                    Area(right, if (foot > 0) 282 + more else h - 22 - 76, 254f, 76f), 16f, 16f, 20f, 27f, 16f, 23f, 28f,
                ),
                presets = when (presets) {
                    PresetLayout.NONE -> null
                    // Three columns only have room for the logos.
                    PresetLayout.SIDE -> beside(
                        Area(right, 98f, 254f, h - 98 - 22), 3, 8f, Area(right + 182, 12f, 72f, 76f),
                        PresetStyle(true, 16f, 4f, 0f, 58f, 15f, 28f, 0f, 70f, 0f), 18f, 20f,
                    )
                    else -> below(w, h, 96f, 28f, 8f, 76f, presets.perPage, pages) { card ->
                        if (card < 90) PresetStyle(true, 16f, 4f, 0f, 54f, 14f, 26f, 0f, card - 6, 0f)
                        else PresetStyle(true, 16f, 6f, 4f, 38f, 11f, 20f, 21f, card - 12, 17f)
                    }
                },
                sheet = SMALL_SHEET,
            )
        }

        /** Eight in a row: the logo above the name. On narrow windows the names need two lines. */
        private val STACKED = { card: Float ->
            if (card < 150) PresetStyle(true, 20f, 6f, 5f, 44f, 12f, 23f, 21f, card - 8, 20f)
            else PresetStyle(true, 20f, 6f, 7f, 54f, 14f, 27f, 26f, card - 8, 22f)
        }

        private fun below(w: Float, h: Float, high: Float, pad: Float, gap: Float, turn: Float, count: Int, pages: Int, style: (card: Float) -> PresetStyle): PresetBlock {
            val turning = if (pages > 1) turn + gap else 0f
            val card = (w - 2 * pad - turning - gap * (count - 1)) / count
            val inside = if (high > 100) 114f else 82f
            // The line on top of the strip is part of its height.
            val y = h - high + 1 + (high - 1 - inside) / 2
            return PresetBlock(
                List(count) { Area(pad + it * (card + gap), y, card, inside) }, style(card),
                Area(w - pad - turn, y, turn, inside), if (high > 100) (if (turn > 110) 27f else 26f) else 20f, if (high > 100) (if (turn > 110) 31f else 30f) else 24f,
                Area(0f, h - high, w, high),
            )
        }

        private fun beside(area: Area, columns: Int, gap: Float, turn: Area, style: PresetStyle, turnText: Float = 27f, turnIcon: Float = 31f): PresetBlock {
            val rows = 12 / columns
            val w = (area.w - gap * (columns - 1)) / columns
            val h = (area.h - gap * (rows - 1)) / rows
            return PresetBlock(
                List(12) { Area(area.x + it % columns * (w + gap), area.y + it / columns * (h + gap), w, h) },
                style, turn, turnText, turnIcon, null,
            )
        }
    }
}
