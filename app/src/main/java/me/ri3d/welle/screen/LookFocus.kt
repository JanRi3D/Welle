package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.ui.Host

/**
 * Makes a change that may build the screen again, and then puts a rotary knob back on the button it was
 * on. The new screen has the same buttons in the same order, at least up to this one.
 */
internal fun Host.keepFocus(change: () -> Unit) {
    val window = activity.window.decorView
    val place = window.getFocusables(View.FOCUS_DOWN).indexOf(window.findFocus())
    change()
    window.getFocusables(View.FOCUS_DOWN).getOrNull(place)?.requestFocus()
}
