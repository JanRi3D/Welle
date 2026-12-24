package me.ri3d.welle.logo

/** How a picture of any shape becomes a square logo without transparent parts: it lies on a plate. */
internal class LogoPlate(
    /** The part of the picture that is used. Around it there is nothing to see. */
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val colour: Int,
    /** What stays free on each side, as a share of the plate. */
    val margin: Float,
) {
    val width get() = right - left
    val height get() = bottom - top

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()
        const val DARK = 0xFF16191B.toInt()

        /** For a picture that has its own background, and for one without. */
        private const val SMALL_MARGIN = 0.05f
        private const val MARGIN = 0.1f

        /** Less than that cannot be seen, and more than that hides what is behind it. */
        private const val FAINT = 24
        private const val SOLID = 200

        /** Lighter colours do not stand out from white, and darker ones not from the dark plate. */
        private const val LIGHT = 0.57
        private const val BLACK = 0.05

        /** The plate for a picture, given as its colours line by line. Null when there is nothing to see. */
        fun under(pixels: IntArray, width: Int, height: Int): LogoPlate? {
            var left = width
            var top = height
            var right = 0
            var bottom = 0
            var solid = 0
            for (y in 0 until height) for (x in 0 until width) {
                val alpha = pixels[y * width + x] ushr 24
                if (alpha < FAINT) continue
                if (x < left) left = x
                if (x >= right) right = x + 1
                if (y < top) top = y
                bottom = y + 1
                if (alpha >= SOLID) solid++
            }
            if (right <= left) return null

            fun plate(colour: Int, margin: Float) = LogoPlate(left, top, right, bottom, colour, margin)
            val w = right - left
            val h = bottom - top
            // Round corners alone do not make a picture transparent.
            if (solid < 0.94 * w * h) {
                return plate(if (standsOutFromWhite(pixels, width, left, top, right, bottom)) WHITE else DARK, MARGIN)
            }
            val edge = ArrayList<Int>()
            for (x in left until right) edge += listOf(pixels[top * width + x], pixels[(bottom - 1) * width + x])
            for (y in top until bottom) edge += listOf(pixels[y * width + left], pixels[y * width + right - 1])
            val solidEdge = edge.filter { it ushr 24 >= SOLID }
            val colour = mainColour(solidEdge)
            return when {
                Math.abs(w - h) * 33 <= maxOf(w, h) -> plate(colour, 0f)
                solidEdge.count { isClose(it, colour) } >= 0.85 * solidEdge.size -> plate(colour, SMALL_MARGIN)
                else -> plate(WHITE, SMALL_MARGIN)
            }
        }

        /** The colour that most of these have, more or less. */
        private fun mainColour(colours: List<Int>): Int {
            val most = colours.groupBy { it and 0xF0F0F0 }.values.maxByOrNull { it.size } ?: return WHITE
            fun mean(shift: Int) = most.sumOf { it shr shift and 0xFF } / most.size
            return 0xFF shl 24 or (mean(16) shl 16) or (mean(8) shl 8) or mean(0)
        }

        private fun isClose(a: Int, b: Int) = (0..16 step 8).all { Math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) <= 28 }

        /** Looks at the outline only: white letters inside a red circle can be read on any plate. */
        private fun standsOutFromWhite(pixels: IntArray, stride: Int, left: Int, top: Int, right: Int, bottom: Int): Boolean {
            val near = maxOf(2, minOf(right - left, bottom - top) / 100)
            fun isClear(x: Int, y: Int) = x < left || x >= right || y < top || y >= bottom || pixels[y * stride + x] ushr 24 < FAINT
            var tooLight = 0
            var tooDark = 0
            for (y in top until bottom) for (x in left until right) {
                val colour = pixels[y * stride + x]
                if (colour ushr 24 < SOLID) continue
                if (!isClear(x - near, y) && !isClear(x + near, y) && !isClear(x, y - near) && !isClear(x, y + near)) continue
                val brightness = brightness(colour)
                if (brightness > LIGHT) tooLight++
                if (brightness < BLACK) tooDark++
            }
            return tooLight <= tooDark
        }

        /** 0 for black to 1 for white, as the eye sees it. */
        private fun brightness(colour: Int): Double {
            fun part(shift: Int) = (colour shr shift and 0xFF) / 255.0
            return 0.2126 * part(16) * part(16) + 0.7152 * part(8) * part(8) + 0.0722 * part(0) * part(0)
        }
    }
}
