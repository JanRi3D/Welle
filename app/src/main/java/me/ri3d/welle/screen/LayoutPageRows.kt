package me.ri3d.welle.screen

import android.view.View
import android.view.ViewGroup
import me.ri3d.welle.ui.Board

// What several pages of the settings do with their rows.

/** Gives a row the height it needs after its text changed. */
internal fun Row.refit() {
    var board = parent
    while (board is Board) {
        board.rearrange()
        board = board.parent
    }
}

/** A setting that has no effect at the moment is dim and cannot be changed. */
internal fun Row.usable(yes: Boolean) {
    alpha = if (yes) 1f else .4f
    enable(yes)
}

private fun View.enable(yes: Boolean) {
    isEnabled = yes
    isFocusable = yes && isClickable
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).enable(yes)
}
