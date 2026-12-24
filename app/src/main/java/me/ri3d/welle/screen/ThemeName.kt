package me.ri3d.welle.screen

import me.ri3d.welle.ui.Label

/**
 * Sets a name that comes from a file, so it may be long: it gets smaller than [most] then, and goes on a
 * second line before it is too small to read. A single word cannot do that and gets a little smaller still.
 */
internal fun Label.fitName(most: Float, width: Float) {
    val least = if (' ' in text) 19f else 15f
    size = most
    // Leaves some room, for views end at whole pixels.
    while (size > least && wide() > width - 2) size--
    line = size * 1.24f
}
