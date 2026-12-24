package me.ri3d.welle.screen

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookOwnPictureTest {
    @Test
    fun `small pictures are read as they are`() {
        assertEquals(1, PictureSize.sample(800, 480))
        assertEquals(1, PictureSize.sample(2400, 1600))
        assertEquals(1f, PictureSize.scale(800, 480), 0f)
        assertEquals(1f, PictureSize.scale(1600, 1600), 0f)
    }

    @Test
    fun `large photos need little memory and end up with 1600 pixels at most`() {
        for ((wide, high) in listOf(4000 to 3000, 3000 to 4000, 9248 to 6936, 12000 to 9000, 30000 to 100, 1601 to 1200)) {
            val sample = PictureSize.sample(wide, high)
            val readWide = wide / sample
            val readHigh = high / sample
            assertTrue("$wide x $high is read as $readWide x $readHigh", readWide <= 2400 && readHigh <= 2400)
            val scale = PictureSize.scale(readWide, readHigh)
            assertTrue(Math.round(readWide * scale) <= 1600 && Math.round(readHigh * scale) <= 1600)
            assertTrue("not smaller than needed", maxOf(readWide, readHigh) * scale > 1200)
        }
    }

    @Test
    fun `photos are turned as the camera was held`() {
        assertEquals(0f, PictureSize.turn(ExifInterface.ORIENTATION_NORMAL), 0f)
        assertEquals(0f, PictureSize.turn(ExifInterface.ORIENTATION_UNDEFINED), 0f)
        assertEquals(90f, PictureSize.turn(ExifInterface.ORIENTATION_ROTATE_90), 0f)
        assertEquals(180f, PictureSize.turn(ExifInterface.ORIENTATION_ROTATE_180), 0f)
        assertEquals(270f, PictureSize.turn(ExifInterface.ORIENTATION_ROTATE_270), 0f)
    }
}
