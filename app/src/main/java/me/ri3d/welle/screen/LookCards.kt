package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit

/**
 * Cards of the same size, side by side and in as many rows as it takes. [across] tells how many stand
 * next to each other on a page of some width, [high] what height a card of some width needs.
 */
class LookCards(
    kit: Kit,
    private val cards: List<View>,
    private val gap: Float,
    private val across: (width: Float) -> Int,
    private val high: (width: Float) -> Float,
) : Board(kit) {
    init {
        cards.forEach(::add)
    }

    /** The height that all cards need on a page of this width. */
    fun tall(width: Float): Float {
        val rows = rows(across(width))
        return rows * high(part(width, across(width))) + (rows - 1) * gap
    }

    /** The cards share whatever height there is. */
    override fun arrange(w: Float, h: Float) {
        val across = across(w)
        val wide = part(w, across)
        val tall = part(h, rows(across))
        cards.forEachIndexed { i, card -> card.at(i % across * (wide + gap), i / across * (tall + gap), wide, tall) }
    }

    private fun rows(across: Int) = maxOf(1, (cards.size + across - 1) / across)

    /** The size of each of [count] cards that share a length. */
    private fun part(length: Float, count: Int) = (length - gap * (count - 1)) / count
}
