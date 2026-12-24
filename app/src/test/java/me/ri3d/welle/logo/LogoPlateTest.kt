package me.ri3d.welle.logo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogoPlateTest {
    private val clear = 0
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val red = 0xFFE2001A.toInt()
    private val blue = 0xFF00529F.toInt()

    private fun plate(width: Int, height: Int, colour: (x: Int, y: Int) -> Int) =
        LogoPlate.under(IntArray(width * height) { colour(it % width, it / width) }, width, height)

    /** A logo without a background: a thick cross. */
    private fun cross(colour: Int) = plate(100, 100) { x, y -> if (x in 40..59 || y in 40..59) colour else clear }!!

    @Test
    fun `puts a logo without a background on what it stands out from`() {
        assertEquals(LogoPlate.DARK, cross(white).colour)
        assertEquals("yellow cannot be read on white", LogoPlate.DARK, cross(0xFFFFE600.toInt()).colour)
        assertEquals(LogoPlate.WHITE, cross(black).colour)
        assertEquals(LogoPlate.WHITE, cross(red).colour)
        assertEquals(LogoPlate.WHITE, cross(blue).colour)
        assertEquals(0.1f, cross(blue).margin)
    }

    @Test
    fun `looks at the outline of a logo and not at what is inside`() {
        fun disc(outside: Int, inside: Int) = plate(200, 200) { x, y ->
            val r = Math.hypot(x - 99.5, y - 99.5)
            if (r > 100) clear else if (r > 85) outside else inside
        }!!
        assertEquals("a white disc with a red ring", LogoPlate.WHITE, disc(red, white).colour)
        assertEquals("a black disc with a white ring", LogoPlate.DARK, disc(white, black).colour)
    }

    @Test
    fun `fills the square with a square picture`() {
        val plate = plate(64, 64) { x, _ -> if (x < 60) blue else red }!!
        assertEquals(0f, plate.margin)
        assertEquals(listOf(0, 0, 64, 64), listOf(plate.left, plate.top, plate.right, plate.bottom))
        assertEquals("nearly square is square enough", 0f, plate(100, 98) { _, _ -> blue }!!.margin)
    }

    @Test
    fun `fills round corners with the colour next to them`() {
        val icon = plate(100, 100) { x, y ->
            val dx = maxOf(18 - x, x - 81, 0)
            val dy = maxOf(18 - y, y - 81, 0)
            if (dx * dx + dy * dy > 18 * 18) clear else if (x in 30..70 && y in 30..70) white else blue
        }!!
        assertEquals(blue, icon.colour)
        assertEquals(0f, icon.margin)
    }

    @Test
    fun `continues the background of a wide picture`() {
        val wide = plate(300, 100) { x, y -> if (x in 50..250 && y in 20..80) white else blue }!!
        assertEquals(blue, wide.colour)
        assertEquals(0.05f, wide.margin)
        val noisy = plate(300, 100) { x, y -> 0xFF0A141E.toInt() + (x + y) % 5 * 0x010101 }!!
        for ((shift, value) in listOf(16 to 0x0C, 8 to 0x16, 0 to 0x20)) assertEquals("as in a JPEG", value.toFloat(), (noisy.colour shr shift and 0xFF).toFloat(), 3f)
    }

    @Test
    fun `puts a wide photo on white`() {
        val photo = plate(300, 100) { x, y -> 0xFF000000.toInt() or (x * 255 / 300 shl 16) or (y * 255 / 100 shl 8) }!!
        assertEquals(LogoPlate.WHITE, photo.colour)
    }

    @Test
    fun `cuts off what is empty around a logo`() {
        val plate = plate(200, 100) { x, y -> if (x in 20..179 && y in 30..69 && (x + y) % 3 != 0) red else 0x05FFFFFF }!!
        assertEquals(listOf(20, 30, 180, 70), listOf(plate.left, plate.top, plate.right, plate.bottom))
        assertEquals(160, plate.width)
        assertEquals(40, plate.height)
    }

    @Test
    fun `has none for an empty picture`() {
        assertNull(plate(50, 50) { _, _ -> clear })
        assertNull(plate(50, 50) { _, _ -> 0x10FF0000 })
    }

    @Test
    fun `can handle the smallest pictures`() {
        assertEquals(red, plate(1, 1) { _, _ -> red }!!.colour)
        assertEquals(LogoPlate.WHITE, plate(1, 100) { _, y -> if (y % 2 == 0) red else blue }!!.colour)
    }
}
