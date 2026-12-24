package me.ri3d.welle.screen

import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** Cards in rows, all as high as the one that needs the most. */
internal fun themeCards(kit: Kit, cards: List<ThemeCard>, across: (width: Float) -> Int) =
    LookCards(kit, cards, 14f, across) { width -> cards.maxOf { it.high(width) } }

/** A card that shows the radio in some colours, with a name and maybe a note under it. */
class ThemeCard(kit: Kit, name: String, note: String, day: Palette, night: Palette = day) : Tap(kit) {
    private val preview = add(ThemePreview(kit, day, night))
    private val name = add(Label(kit, 25f, Weight.SEMIBOLD, maxLines = 3, middle = true, least = 15f)).also { it.text = name }
    private val note = add(Label(kit, 19f, Weight.MEDIUM, 24f, maxLines = 2, least = 17f)).also { it.text = note }

    var chosen = false
        set(value) {
            field = value
            isSelected = value
            fill = if (value) P.fg else P.ground
            border = if (value) P.fg else P.edge
            name.color = if (value) P.ground else P.fg
            // 86 %
            note.color = name.color and 0xFFFFFF or (219 shl 24)
        }

    init {
        radius = 22f
        chosen = false
        contentDescription = if (note.isEmpty()) name else "$name. $note"
    }

    /** The height of the card when it is [width] units wide. */
    fun high(width: Float) = textTop(width) + nameHigh(width) + noteHigh(width) + above + 2

    /** Above and below the texts. */
    private val above get() = if (note.text.isEmpty()) 17.5f else 13.5f

    private fun textTop(width: Float) = SIDE + ThemePreview.high(width - 2 * SIDE) + above
    private fun textWide(width: Float) = width - 2 * SIDE - 12

    private fun nameHigh(width: Float): Float {
        name.fitName(25f, textWide(width))
        return maxOf(31f, name.tall(textWide(width)))
    }

    private fun noteHigh(width: Float) = if (note.text.isEmpty()) 0f else note.tall(textWide(width))

    override fun arrange(w: Float, h: Float) {
        preview.at(SIDE, SIDE, w - 2 * SIDE, ThemePreview.high(w - 2 * SIDE))
        val nameHigh = nameHigh(w)
        name.at(SIDE + 6, textTop(w), textWide(w), nameHigh)
        note.at(SIDE + 6, textTop(w) + nameHigh, textWide(w), noteHigh(w))
    }

    private companion object {
        val P = Palette.SETTINGS

        /** From the edge of the card to the preview, with the border. */
        const val SIDE = 14f
    }
}
