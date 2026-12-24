package me.ri3d.welle.audio

enum class Codec {
    /** DAB+: access units without any header, 960 samples instead of 1024. */
    AAC_960,

    /** Web radio: access units with their ADTS header. */
    AAC,

    /** The older DAB. */
    MP2,
    MP3,
}

/**
 * How a programme is packed.
 *
 * [rate] is what the station says: for [Codec.AAC_960] the rate that comes out of the decoder (with
 * [sbr] the core runs at half of it), for all others the one in the header of the frame.
 */
data class Format(
    val codec: Codec,
    val rate: Int,
    val channels: Int,
    val sbr: Boolean = false,
    val ps: Boolean = false,
) {
    /** How long one frame sounds, in microseconds. */
    val frameUs: Long
        get() {
            val samples = when (codec) {
                Codec.AAC_960 -> if (sbr) 1920 else 960
                Codec.AAC -> 1024
                Codec.MP2 -> 1152
                Codec.MP3 -> if (rate >= 32000) 1152 else 576
            }
            return samples * 1_000_000L / rate
        }
}

/** The line of text a station sends. [title] and [artist] are only set when it names a song. */
data class RadioText(val text: String, val title: String = "", val artist: String = "") {
    val isSong get() = title.isNotEmpty()
}

/** A picture a station sends, as a JPEG or PNG file. Two slides are the same when their [id] is. */
class Slide(val data: ByteArray, val id: Long) {
    override fun equals(other: Any?) = other is Slide && other.id == id
    override fun hashCode() = id.hashCode()
}

/** Where a source, the tuner or a web stream, puts what it receives. Any thread, but one at a time. */
interface Sink {
    /** Comes before the first [frame] and whenever the packing changes. */
    fun format(format: Format)

    /** One packed frame. The array belongs to the sink from now on. */
    fun frame(data: ByteArray)

    fun text(text: RadioText)
    fun slide(slide: Slide)

    /** What comes next does not go on from what came before, even if it is the same. */
    fun startOver() = Unit
}
