package me.ri3d.welle.ui

import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.sqrt

/** Reads the `d` of an SVG path. Arcs must not be rotated; no icon of the design has such a one. */
fun svgPath(data: String): Path = SvgPath(data).read()

private class SvgPath(private val data: String) {
    private val path = Path()
    private var at = 0
    private var x = 0f
    private var y = 0f
    private var startX = 0f
    private var startY = 0f

    /** The last control point, which smooth curves mirror. */
    private var curveX = 0f
    private var curveY = 0f

    fun read(): Path {
        var command = ' '
        var before = ' '
        while (skip()) {
            if (data[at].isLetter()) command = data[at++]
            draw(command, before)
            before = command
            // More numbers after a move are lines.
            if (command == 'M') command = 'L' else if (command == 'm') command = 'l'
        }
        return path
    }

    private fun draw(command: Char, before: Char) {
        val fromX = if (command.isLowerCase()) x else 0f
        val fromY = if (command.isLowerCase()) y else 0f
        when (command.uppercaseChar()) {
            'M' -> {
                to(fromX + number(), fromY + number())
                path.moveTo(x, y)
                startX = x
                startY = y
            }
            'L' -> line(fromX + number(), fromY + number())
            'H' -> line(fromX + number(), y)
            'V' -> line(x, fromY + number())
            'C', 'S' -> {
                val smooth = command.uppercaseChar() == 'S'
                val mirrored = smooth && before.uppercaseChar() in "CS"
                val x1 = if (smooth) (if (mirrored) 2 * x - curveX else x) else fromX + number()
                val y1 = if (smooth) (if (mirrored) 2 * y - curveY else y) else fromY + number()
                curveX = fromX + number()
                curveY = fromY + number()
                to(fromX + number(), fromY + number())
                path.cubicTo(x1, y1, curveX, curveY, x, y)
            }
            'Q', 'T' -> {
                val mirrored = before.uppercaseChar() in "QT"
                if (command.uppercaseChar() == 'Q') {
                    curveX = fromX + number()
                    curveY = fromY + number()
                } else {
                    curveX = if (mirrored) 2 * x - curveX else x
                    curveY = if (mirrored) 2 * y - curveY else y
                }
                to(fromX + number(), fromY + number())
                path.quadTo(curveX, curveY, x, y)
            }
            'A' -> {
                val rx = number()
                val ry = number()
                number()
                val large = flag()
                val clockwise = flag()
                arc(rx, ry, large, clockwise, fromX + number(), fromY + number())
            }
            'Z' -> {
                path.close()
                to(startX, startY)
            }
            else -> throw IllegalArgumentException("$command in $data")
        }
    }

    private fun line(toX: Float, toY: Float) {
        to(toX, toY)
        path.lineTo(x, y)
    }

    private fun to(toX: Float, toY: Float) {
        x = toX
        y = toY
    }

    /** From the end points to the middle and the angles, as in appendix B.2.4 of the SVG specification. */
    private fun arc(radiusX: Float, radiusY: Float, large: Boolean, clockwise: Boolean, toX: Float, toY: Float) {
        val dx = (x - toX) / 2
        val dy = (y - toY) / 2
        if (dx == 0f && dy == 0f) return
        val grow = sqrt(max(1f, dx * dx / (radiusX * radiusX) + dy * dy / (radiusY * radiusY)))
        val rx = radiusX * grow
        val ry = radiusY * grow
        val part = rx * rx * dy * dy + ry * ry * dx * dx
        val side = sqrt(max(0f, (rx * rx * ry * ry - part) / part)) * if (large == clockwise) -1 else 1
        val cx = side * rx * dy / ry
        val cy = -side * ry * dx / rx
        val from = angle((dx - cx) / rx, (dy - cy) / ry)
        var sweep = angle((-dx - cx) / rx, (-dy - cy) / ry) - from
        if (clockwise && sweep < 0) sweep += 360f
        if (!clockwise && sweep > 0) sweep -= 360f
        val midX = cx + (x + toX) / 2
        val midY = cy + (y + toY) / 2
        path.arcTo(RectF(midX - rx, midY - ry, midX + rx, midY + ry), from, sweep)
        to(toX, toY)
    }

    private fun angle(ux: Float, uy: Float): Float {
        val cos = (ux / sqrt(ux * ux + uy * uy)).coerceIn(-1f, 1f)
        val angle = Math.toDegrees(acos(cos).toDouble()).toFloat()
        return if (uy < 0) -angle else angle
    }

    private fun skip(): Boolean {
        while (at < data.length && (data[at] == ' ' || data[at] == ',' || data[at] == '\n')) at++
        return at < data.length
    }

    private fun flag(): Boolean {
        skip()
        return data[at++] == '1'
    }

    private fun number(): Float {
        skip()
        val start = at
        if (data[at] == '-' || data[at] == '+') at++
        var dot = false
        while (at < data.length && (data[at].isDigit() || (data[at] == '.' && !dot))) {
            if (data[at] == '.') dot = true
            at++
        }
        require(at > start) { "No number at $start in $data" }
        return data.substring(start, at).toFloat().let { if (abs(it) < 1e-6f) 0f else it }
    }
}
