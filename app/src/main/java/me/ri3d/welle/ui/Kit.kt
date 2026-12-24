package me.ri3d.welle.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import me.ri3d.welle.data.Logos
import me.ri3d.welle.look.Palette

/**
 * What every view needs: the scale of the design, the fonts and the texts in the chosen language.
 *
 * All positions and sizes in the code are units of the design, which is drawn 720 units high. [k] is
 * how many pixels one unit has on this screen.
 */
class Kit(val context: Context, val k: Float, private val texts: Resources, val logos: Logos? = null) {
    /** Letters on the tile of a station whose logo was looked for and not found. */
    val hollowInk = Palette.hex("#A9C2BD")

    /** Units to pixels. */
    fun px(units: Float): Float = units * k

    fun text(id: Int, vararg args: Any): String = if (args.isEmpty()) texts.getString(id) else texts.getString(id, *args)

    fun texts(id: Int): Array<String> = texts.getStringArray(id)

    fun count(id: Int, n: Int, vararg args: Any): String = texts.getQuantityString(id, n, *args)

    /** The language of the texts, for dates and numbers. */
    @Suppress("DEPRECATION")
    val locale: java.util.Locale get() = texts.configuration.locale

    /** The same look on another scale, for the radio screen of small displays. */
    fun scaled(k: Float) = Kit(context, k, texts, logos)

    fun font(weight: Weight): Typeface = fonts.getOrPut(weight) { Typeface.createFromAsset(context.assets, "fonts/" + weight.file) }

    private companion object {
        val fonts = HashMap<Weight, Typeface>()
    }
}

enum class Weight(val file: String) {
    REGULAR("Barlow-Regular.ttf"),
    MEDIUM("Barlow-Medium.ttf"),
    SEMIBOLD("Barlow-SemiBold.ttf"),
}
