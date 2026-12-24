package me.ri3d.welle.dab

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import org.omri.radio.impl.RadioServiceDabImpl
import org.omri.radio.impl.TextualDabDynamicLabelImpl
import org.omri.radio.impl.VisualDabSlideShowImpl

// What the library finds, in Welle's own terms.

/** Null if it is nothing to listen to: data, encrypted, in a format that nobody can play, or without a name. */
internal fun RadioServiceDabImpl.toStation(): Station? {
    if (!isProgrammeService || isCaProtected) return null
    val sound = components.firstOrNull { it.isScPrimary && it.tmId == 0 && !it.isScCaFlagSet } ?: return null
    if (sound.serviceComponentType != 63 && sound.serviceComponentType != 0) return null
    val name = DabText.clean(serviceLabel.orEmpty()).ifEmpty { DabText.clean(shortLabel.orEmpty()) }.ifEmpty { return null }
    val ensemble = DabText.clean(ensembleLabel.orEmpty()).ifEmpty { DabText.clean(ensembleShortLabel.orEmpty()) }
    return Station(
        id = Station.dabId(serviceId),
        name = name,
        source = Source.DAB,
        sid = serviceId,
        ecc = if (ensembleEcc == 0xFF) 0 else ensembleEcc,
        plus = sound.serviceComponentType == 63,
        kbps = sound.scBitrate,
        spots = listOf(Spot(ensembleFrequency / 1000, ensembleId, ensemble)),
    )
}

/** Title and artist come from DL Plus alone, and only while the song is on. */
internal fun TextualDabDynamicLabelImpl.toRadioText(): RadioText {
    val text = DabText.read(bytes, charset)
    val title = item(1)
    return if (isItemRunning && title.isNotEmpty()) RadioText(text, title, item(4)) else RadioText(text)
}

private fun TextualDabDynamicLabelImpl.item(type: Int) =
    items.firstOrNull { it.dlPlusContentType == type }?.let { DabText.read(it.bytes, it.charset) }.orEmpty()

/** Null if it is neither a JPEG nor a PNG file. */
internal fun VisualDabSlideShowImpl.toSlide(): Slide? {
    val data = visualData
    val isPicture = data.startsWith(0xFF, 0xD8, 0xFF) || data.startsWith(0x89, 'P'.code, 'N'.code, 'G'.code)
    return if (isPicture) Slide(data, fingerprint(data)) else null
}

private fun ByteArray.startsWith(vararg bytes: Int) = size > bytes.size && bytes.indices.all { this[it] == bytes[it].toByte() }

/** FNV-1a with 64 bits: the same for the same bytes, also after a restart. */
private fun fingerprint(data: ByteArray): Long {
    var hash = -0x340d631b7bdddcdbL
    for (byte in data) hash = (hash xor (byte.toLong() and 0xFF)) * 0x100000001B3L
    return hash
}
