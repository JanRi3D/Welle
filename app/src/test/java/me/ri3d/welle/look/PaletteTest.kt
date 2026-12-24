package me.ri3d.welle.look

import android.graphics.Color
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.net.URLClassLoader

class PaletteTest {
    /** The palette of the settings is made of a sky, and a sky is made of palettes. */
    @Test
    fun paletteAndSkiesCanBeNeededInAnyOrder() {
        val places = listOf(Palette::class, Color::class, Unit::class).map { it.java.protectionDomain!!.codeSource.location }.toTypedArray()
        for (order in listOf(listOf("Skies", "Palette"), listOf("Palette", "Skies"))) {
            val fresh = URLClassLoader(places, null)
            for (name in order) assertNotNull(Class.forName("me.ri3d.welle.look.$name", true, fresh))
        }
    }
}
