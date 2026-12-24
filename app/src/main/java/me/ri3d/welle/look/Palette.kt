package me.ri3d.welle.look

import android.graphics.Color
import me.ri3d.welle.data.Accent

/** The colours of the radio, station and scan screens. The names are those of the design. */
data class Palette(
    /** The large area behind the name of the station. */
    val sky: Int,
    /** Everything around it. */
    val ground: Int,
    val fg: Int,
    val muted: Int,
    /** Buttons and cards. */
    val well: Int,
    val edge: Int,
    val line: Int,
    /** Marks on the dial, half transparent. */
    val tick: Int,
    /** The main button and the needle, and what is written on it. */
    val main: Int,
    val ink: Int,
    val light: Boolean,
) {
    companion object {
        /** The settings keep these colours whatever theme is chosen, so that there is always a way back. */
        val SETTINGS by lazy { // The skies need this class themselves.
            Skies.NIGHT.with(Accent.AMBER).copy(
                well = hex("#0B1B1C"),
                edge = hex("#335552"),
                line = hex("#2B4A48"),
            )
        }

        /** Borders and text of buttons that take something away. */
        val DANGER_EDGE = hex("#F0A89A")
        val DANGER_TEXT = hex("#FFC3B7")

        /** Longer text in dialogs and on the information pages. */
        val PROSE = hex("#C3D6D2")

        /** Lies over the screen behind a dialog. */
        val SCRIM = Color.argb(204, 3, 10, 10)

        /** Tiles of stations without a logo, and the letters on them. */
        val TINTS = intArrayOf(hex("#8E3B46"), hex("#2F6F73"), hex("#7A5A1C"), hex("#4A5A9A"), hex("#6B4A86"), hex("#3C6B45"))
        val ON_TINT = hex("#FFF6EE")

        fun hex(text: String): Int = Color.parseColor(text)
    }
}

/** A palette whose accent is still open: the listener picks it on the Look page. */
class Sky(
    sky: String, ground: String, fg: String, muted: String, well: String, edge: String, line: String,
    tickAlpha: Int, private val light: Boolean = false,
) {
    private val base = Palette(
        Palette.hex(sky), Palette.hex(ground), Palette.hex(fg), Palette.hex(muted), Palette.hex(well), Palette.hex(edge),
        Palette.hex(line), tick(Palette.hex(fg), tickAlpha), 0, 0, light,
    )

    fun with(accent: Accent): Palette = base.copy(main = accent.shade(light), ink = accent.ink)

    private fun tick(fg: Int, alpha: Int) = Color.argb(alpha, Color.red(fg), Color.green(fg), Color.blue(fg))
}

/** The four skies of the built-in theme Horizon. */
object Skies {
    private const val ON_LIGHT = 107 // 42 %
    private const val ON_DARK = 117 // 46 %

    val DAWN = Sky("#CDCFE6", "#E6E7F2", "#1B1D33", "#474A6A", "#FBFBFE", "#B9BCD6", "#CDCFE6", ON_LIGHT, light = true)
    val DAY = Sky("#C5DEE2", "#E2EBE8", "#0E2526", "#3B5553", "#FBFDFC", "#AFC4BE", "#C9D8D3", ON_LIGHT, light = true)
    val DUSK = Sky("#55374F", "#22151F", "#FFF3EA", "#DCC3CC", "#3A2735", "#5F4358", "#3A2735", ON_DARK)
    val NIGHT = Sky("#15302F", "#0B1B1C", "#F2F6F1", "#A9C2BD", "#1A3231", "#335552", "#1F3B3A", ON_DARK)
}

/** Amber, mint or sky blue: a stronger tone on light skies, a softer one on dark skies. */
fun Accent.shade(light: Boolean): Int = Palette.hex(
    when (this) {
        Accent.AMBER -> if (light) "#FF8F45" else "#FFB063"
        Accent.MINT -> if (light) "#51C9AC" else "#96EBD7"
        Accent.BLUE -> if (light) "#66B8FF" else "#ACD8FF"
    },
)

val Accent.ink: Int
    get() = Palette.hex(
        when (this) {
            Accent.AMBER -> "#1C1712"
            Accent.MINT -> "#0D211C"
            Accent.BLUE -> "#0D1B29"
        },
    )
