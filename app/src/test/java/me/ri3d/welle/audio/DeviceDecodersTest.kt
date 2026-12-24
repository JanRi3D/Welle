package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceDecodersTest {
    private val car = listOf(
        "OMX.MTK.VIDEO.DECODER.AVC" to listOf("video/avc"),
        "OMX.MTK.AUDIO.DECODER.AAC" to listOf("audio/mp4a-latm"),
        "OMX.mtk.audio.decoder.mpeg" to listOf("audio/mpeg"),
        "OMX.google.mp3.decoder" to listOf("audio/mpeg"),
        "OMX.google.aac.decoder" to listOf("audio/mp4a-latm"),
    )

    private fun choices(codec: Codec, sbr: Boolean = false, all: List<Pair<String, List<String>>> = car) =
        DeviceDecoders.choices(Format(codec, 48000, 2, sbr), all).map { it.name + if (it.explicit) "" else " implicit" }

    @Test
    fun `those of Android come first`() {
        assertEquals(listOf("OMX.google.mp3.decoder", "OMX.mtk.audio.decoder.mpeg"), choices(Codec.MP3))
        assertEquals(listOf("OMX.google.aac.decoder", "OMX.MTK.AUDIO.DECODER.AAC"), choices(Codec.AAC))
        assertEquals(listOf("OMX.google.aac.decoder", "OMX.MTK.AUDIO.DECODER.AAC"), choices(Codec.AAC_960))
    }

    @Test
    fun `SBR can be announced in two ways`() {
        assertEquals(
            listOf("OMX.google.aac.decoder", "OMX.google.aac.decoder implicit", "OMX.MTK.AUDIO.DECODER.AAC", "OMX.MTK.AUDIO.DECODER.AAC implicit"),
            choices(Codec.AAC_960, sbr = true),
        )
        assertEquals("the stream tells it itself", 2, choices(Codec.AAC, sbr = true).size)
    }

    @Test
    fun `Layer II goes to whoever may know it`() {
        assertEquals(listOf("OMX.mtk.audio.decoder.mpeg"), choices(Codec.MP2))
        val phone = listOf(
            "c2.android.mp3.decoder" to listOf("audio/mpeg"),
            "c2.vendor.mpeg.decoder" to listOf("audio/mpeg", "audio/mpeg-L2"),
            "OMX.other.mp2" to listOf("audio/MPEG-L2"),
        )
        val choices = DeviceDecoders.choices(Format(Codec.MP2, 48000, 2), phone)
        assertEquals(
            listOf("c2.vendor.mpeg.decoder" to "audio/mpeg-L2", "OMX.other.mp2" to "audio/MPEG-L2", "c2.vendor.mpeg.decoder" to "audio/mpeg"),
            choices.map { it.name to it.mime },
        )
        assertEquals(emptyList<String>(), choices(Codec.MP2, all = car.filter { "mtk" !in it.first }))
    }
}
