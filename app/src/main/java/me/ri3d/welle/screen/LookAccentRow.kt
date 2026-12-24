package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import me.ri3d.welle.data.Accent
import me.ri3d.welle.look.Palette
import me.ri3d.welle.look.shade
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Ring
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** A line to choose one of the colours for the main button. */
class LookAccentRow(kit: Kit, val accent: Accent, name: String) : Tap(kit) {
    private val swatch = add(Board(kit)).apply {
        fill = accent.shade(light = false)
        radius = 16f
    }
    private val name = add(Label(kit, 25f, Weight.SEMIBOLD, 30f, P.fg, middle = true, least = 19f)).also { it.text = name }
    private val ring = add(Ring(kit, false))
    private val line = Paint().apply { color = P.line }

    var chosen = false
        set(value) {
            field = value
            isSelected = value
            ring.on = value
        }

    init {
        contentDescription = name
        overhang = 14f
    }

    override fun arrange(w: Float, h: Float) {
        swatch.at(0f, (h - SWATCH) / 2, SWATCH, SWATCH)
        ring.at(w - Ring.SIZE, (h - Ring.SIZE) / 2, Ring.SIZE, Ring.SIZE)
        name.at(SWATCH + 20, 0f, w - SWATCH - Ring.SIZE - 36, h)
    }

    override fun drawContent(canvas: Canvas) = canvas.drawRect(0f, 0f, width.toFloat(), maxOf(1f, Math.round(kit.k).toFloat()), line)

    companion object {
        /** The height a line needs. */
        const val LEAST = 76f

        private val P = Palette.SETTINGS
        private const val SWATCH = 52f
    }
}
