package me.ri3d.welle.dab

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.omri.radio.impl.RadioServiceDabComponentImpl
import org.omri.radio.impl.RadioServiceDabImpl
import org.omri.radio.impl.TextualDabDynamicLabelImpl
import org.omri.radio.impl.TextualDabDynamicLabelPlusItemImpl
import org.omri.radio.impl.VisualDabSlideShowImpl

class FindsTest {
    private fun part(type: Int = 63, kbps: Int = 96, isPrimary: Boolean = true, mode: Int = 0) = RadioServiceDabComponentImpl().apply {
        serviceComponentType = type
        scBitrate = kbps
        tmId = mode
        setIsScPrimary(isPrimary)
    }

    private fun service(vararg parts: RadioServiceDabComponentImpl) = RadioServiceDabImpl().apply {
        ensembleFrequency = 178_352_000
        ensembleId = 0x10BC
        ensembleEcc = 0xE0
        ensembleLabel = "DR Deutschland  "
        serviceId = 0xD210
        serviceLabel = "Dlf             "
        shortLabel = "Dlf     "
        setIsProgrammeService(true)
        parts.forEach(::addServiceComponent)
    }

    @Test
    fun `a station with several parts is what its primary one is`() {
        val station = service(part(kbps = 32, isPrimary = false), part(type = -1, mode = 3, isPrimary = false), part(kbps = 112)).toStation()
        assertEquals(
            Station("dab:d210", "Dlf", Source.DAB, sid = 0xD210, ecc = 0xE0, scids = 0, plus = true, kbps = 112, spots = listOf(Spot(178352, 0x10BC, "DR Deutschland"))),
            station,
        )
    }

    @Test
    fun `the older DAB, an unknown country and a missing name`() {
        val station = service(part(type = 0, kbps = 192)).apply {
            ensembleEcc = 0xFF
            serviceLabel = "                "
            shortLabel = "Deutsch "
            ensembleLabel = null
        }.toStation()
        assertEquals(false, station?.plus)
        assertEquals(0, station?.ecc)
        assertEquals("Deutsch", station?.name)
        assertEquals("", station?.spots?.single()?.ensemble)
    }

    @Test
    fun `what cannot be listened to is no station`() {
        assertNull(service().toStation())
        assertNull(service(part(isPrimary = false)).toStation())
        assertNull(service(part(type = 5)).toStation())
        assertNull(service(part(mode = 3)).toStation())
        assertNull(service(part()).apply { setIsProgrammeService(false) }.toStation())
        assertNull(service(part()).apply { setIsCaProtected(true) }.toStation())
        assertNull(service(part().apply { setIsScCaFlagSet(true) }).toStation())
        assertNull(service(part()).apply { serviceLabel = " "; shortLabel = null }.toStation())
    }

    private fun label(text: String, isRunning: Boolean, vararg items: Pair<Int, String>) = TextualDabDynamicLabelImpl().apply {
        setTextBytes(text.toByteArray(), 15)
        setItemRunning(isRunning)
        for ((type, name) in items) {
            addDlPlusItem(TextualDabDynamicLabelPlusItemImpl().apply {
                dlPlusContentType = type
                setDlPlusContentText(name.toByteArray(), 15)
            })
        }
    }

    @Test
    fun `only DL Plus names a song`() {
        assertEquals(RadioText("Adele - Hello"), label("Adele - Hello", false).toRadioText())
        assertEquals(RadioText("Adele - Hello"), label("Adele - Hello", true).toRadioText())
        assertEquals(RadioText("Adele - Hello", "Hello", "Adele"), label("Adele - Hello", true, 4 to "Adele", 1 to "Hello ").toRadioText())
        assertEquals(RadioText("Adele - Hello"), label("Adele - Hello", false, 4 to "Adele", 1 to "Hello").toRadioText())
        assertEquals(RadioText("Hello", "Hello"), label("Hello", true, 1 to "Hello", 31 to "Dlf").toRadioText())
        assertEquals(RadioText("Adele"), label("Adele", true, 4 to "Adele").toRadioText())
        assertEquals(RadioText("Next: Adele"), label("Next: Adele", true, 1 to " ", 4 to "Adele").toRadioText())
    }

    private fun slide(vararg bytes: Int) = VisualDabSlideShowImpl().apply { visualData = ByteArray(bytes.size) { bytes[it].toByte() } }.toSlide()

    @Test
    fun `the same picture is the same slide, and only pictures are slides`() {
        val jpeg = slide(0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3)
        assertEquals(jpeg, slide(0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 3))
        assertNotEquals(jpeg, slide(0xFF, 0xD8, 0xFF, 0xE0, 1, 2, 4))
        assertEquals(8, slide(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)?.data?.size)
        assertNull(slide())
        assertNull(slide(0xFF, 0xD8))
        assertNull(slide(0x47, 0x49, 0x46, 0x38, 0x39, 0x61))
    }
}
