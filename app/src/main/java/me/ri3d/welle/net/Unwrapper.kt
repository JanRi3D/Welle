package me.ri3d.welle.net

import me.ri3d.welle.audio.FrameHeader
import me.ri3d.welle.audio.RadioText
import java.io.ByteArrayOutputStream

/** Takes the frames out of files and endless streams: bare ones, transport streams and fragmented MP4. */
internal class Unwrapper(private val song: (RadioText) -> Unit, private val frame: (FrameHeader.Info, ByteArray) -> Unit) {
    private val cutter = FrameCutter(::readTag, ::pass)
    private val transport by lazy { TransportStream(::readTag, cutter::add) }
    private val mp4 by lazy { FragmentedMp4 { data -> FrameHeader.read(data, 0)?.let { pass(it, data) } } }

    private val head = ByteArrayOutputStream()
    private var start = 0L
    private var way = Way.UNKNOWN
    private var idle = 0

    /** What comes will never have sound that can be played. */
    val isHopeless
        get() = when (way) {
            Way.UNKNOWN -> false
            // Tags are no rubbish, but nobody hears them.
            Way.BARE -> cutter.rubbish > 65_536 || idle > 25_000_000
            Way.TRANSPORT -> transport.isForeign || idle > 2_000_000
            Way.MP4 -> mp4.isForeign || idle > 2_000_000
        }

    /** The programme says that it is AAC+. Its frames do not. */
    val isPlus get() = way == Way.MP4 && mp4.isPlus

    /** Another file begins, or only what comes after its first [from] bytes. */
    fun begin(from: Long = 0) {
        way = Way.UNKNOWN
        start = from
        head.reset()
    }

    fun add(data: ByteArray, count: Int = data.size) {
        idle += count
        if (way != Way.UNKNOWN) return hand(data, count)
        head.write(data, 0, count)
        if (head.size() >= HEAD) decide()
    }

    /** The file is over, but the sound may go on in the next. */
    fun end() {
        if (way == Way.UNKNOWN) decide()
        cutter.flush()
    }

    /** What comes next has nothing to do with what came before. */
    fun reset() = cutter.reset()

    private fun decide() {
        val first = head.toByteArray()
        way = when {
            first.size >= 8 && String(first, 4, 4, Charsets.ISO_8859_1) in BOXES -> Way.MP4
            isTransport(first) -> Way.TRANSPORT
            else -> Way.BARE
        }
        when (way) {
            Way.TRANSPORT -> transport.begin()
            Way.MP4 -> mp4.begin(start)
            else -> Unit
        }
        hand(first, first.size)
    }

    private fun hand(data: ByteArray, count: Int) = when (way) {
        Way.TRANSPORT -> transport.add(data, 0, count)
        Way.MP4 -> mp4.add(data, 0, count)
        else -> cutter.add(data, 0, count)
    }

    /** An endless one may be entered in the middle of a packet. */
    private fun isTransport(first: ByteArray) = (0 until minOf(PACKET, first.size)).any { from ->
        first.size >= from + PACKET && (from until first.size step PACKET).all { first[it] == SYNC } && (from == 0 || first.size >= HEAD)
    }

    private fun pass(info: FrameHeader.Info, data: ByteArray) {
        idle = 0
        frame(info, data)
    }

    private fun readTag(tag: ByteArray) {
        Id3.song(tag)?.let(song)
    }

    private enum class Way { UNKNOWN, BARE, TRANSPORT, MP4 }

    private companion object {
        const val PACKET = 188
        const val SYNC: Byte = 0x47

        /** Enough to see several packets. */
        const val HEAD = 4 * PACKET + 1
        val BOXES = setOf("ftyp", "styp", "moov", "moof", "sidx", "emsg", "prft", "free")
    }
}
