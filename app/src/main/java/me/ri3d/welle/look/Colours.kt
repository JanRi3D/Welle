package me.ri3d.welle.look

import kotlin.math.pow
import kotlin.math.roundToInt

private const val WHITE = -1

/** Reads "#2A2019" or "#fff", also without the # or with spaces in it. Null if it is no colour. */
internal fun colour(text: String): Int? {
    val digits = text.filterNot { it.isWhitespace() }.removePrefix("#")
    val all = if (digits.length == 3) digits.map { "$it$it" }.joinToString("") else digits
    if (all.length != 6 || !all.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return all.toInt(16) or (0xFF shl 24)
}

/** The other way round: "#2A2019". */
internal fun colourText(colour: Int): String = "#" + (colour and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** The same colour with something shining through. */
internal fun faint(colour: Int, alpha: Int): Int = colour and 0xFFFFFF or (alpha shl 24)

/** How well two colours can be told apart, as the WCAG measure it: from 1 (not at all) to 21 (black on white). */
internal fun contrast(one: Int, other: Int): Double {
    val a = luminance(one)
    val b = luminance(other)
    return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
}

/** How bright a colour is to the eye, from 0 to 1. */
internal fun luminance(colour: Int): Double {
    fun linear(shift: Int): Double {
        val part = (colour shr shift and 0xFF) / 255.0
        return if (part <= 0.04045) part / 12.92 else ((part + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linear(16) + 0.7152 * linear(8) + 0.0722 * linear(0)
}

/** What can be read best on a colour: white, or nearly black with a touch of that colour. */
internal fun inkOn(colour: Int): Int {
    val dark = nearlyBlack(colour)
    return if (contrast(colour, dark) >= contrast(colour, WHITE)) dark else WHITE
}

/** The same hue at five percent lightness. */
private fun nearlyBlack(colour: Int): Int {
    val parts = listOf(16, 8, 0).map { colour shr it and 0xFF }
    val low = parts.min()
    val span = parts.max() - low
    val (r, g, b) = parts.map { if (span == 0) 13 else ((it - low) * 25.5 / span).roundToInt() }
    return 0xFF shl 24 or (r shl 16) or (g shl 8) or b
}
