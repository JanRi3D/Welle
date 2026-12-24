package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import me.ri3d.welle.look.Palette
import me.ri3d.welle.look.ThemeSet
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

/** A button for one set of colours of a theme. */
class ThemeSetKey(kit: Kit, set: ThemeSet) : Tap(kit) {
    private val disc = add(ThemeDisc(kit, set.palette))
    private val name = add(Label(kit, 25f, Weight.SEMIBOLD, maxLines = 2, middle = true, least = 15f)).also { it.text = set.name }

    var chosen = false
        set(value) {
            field = value
            isSelected = value
            fill = if (value) P.fg else P.ground
            border = if (value) P.fg else P.edge
            name.color = if (value) P.ground else P.fg
        }

    init {
        radius = 20f
        chosen = false
        contentDescription = set.name
    }

    override fun arrange(w: Float, h: Float) {
        val size = minOf(48f, h - 20)
        disc.at(20f, (h - size) / 2, size, size)
        name.fitName(25f, w - size - 50)
        name.at(36 + size, 0f, w - size - 50, h)
    }

    companion object {
        /** The height of a button: what it needs at least, and in the design. */
        const val LEAST = 56f
        const val HIGH = 84f

        private val P = Palette.SETTINGS
    }
}

/** A set of colours as a disc: the sky, and in the middle of it the colour of the main button. */
class ThemeDisc(private val kit: Kit, private val palette: Palette) : View(kit.context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val radius = minOf(x, y)
        val rim = kit.px(2f)
        paint.style = Paint.Style.FILL
        paint.color = palette.sky
        canvas.drawCircle(x, y, radius - rim / 2, paint)
        paint.color = palette.main
        canvas.drawCircle(x, y, radius * DOT, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rim
        paint.color = palette.edge
        canvas.drawCircle(x, y, radius - rim / 2, paint)
    }

    private companion object {
        const val DOT = .42f
    }
}
