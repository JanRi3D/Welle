package me.ri3d.welle.net

import me.ri3d.welle.audio.FrameHeader
import java.io.ByteArrayOutputStream

/**
 * Cuts a stream of sound into its frames. Only what has another header right behind it counts as a frame;
 * everything else is skipped. ID3 tags may stand between frames and go to [tag].
 */
internal class FrameCutter(
    private val tag: (ByteArray) -> Unit,
    private val frame: (FrameHeader.Info, ByteArray) -> Unit,
) {
    private var data = ByteArray(32_768)
    private var start = 0
    private var end = 0

    private val tagBytes = ByteArrayOutputStream()
    private var tagLeft = 0

    /** Bytes without a frame since the last one. */
    var rubbish = 0
        private set

    fun add(bytes: ByteArray, from: Int = 0, count: Int = bytes.size) {
        if (end + count > data.size) {
            val target = if (end - start + count > data.size) ByteArray((end - start + count) * 2) else data
            System.arraycopy(data, start, target, 0, end - start)
            data = target
            end -= start
            start = 0
        }
        System.arraycopy(bytes, from, data, end, count)
        end += count
        cut(false)
    }

    /** Nothing follows for now, so the last frame need not wait for the next one. */
    fun flush() = cut(true)

    /** What comes next has nothing to do with what came before. */
    fun reset() {
        start = 0
        end = 0
        rubbish = 0
        tagLeft = 0
        tagBytes.reset()
    }

    private fun cut(last: Boolean) {
        while (true) {
            if (tagLeft > 0 && !readTag()) return
            if (end - start < FrameHeader.LENGTH) return
            if (Id3.startsAt(data, start)) {
                if (end - start < Id3.HEADER) return
                val size = Id3.size(data, start)
                if (size in 1..LONGEST_TAG) {
                    tagLeft = size
                    continue
                }
            }
            val info = FrameHeader.read(data, start)
            if (info != null) {
                val next = start + info.size
                if (end - next < FrameHeader.LENGTH && !(last && next <= end)) return
                if (end - next < FrameHeader.LENGTH || fits(info, next)) {
                    frame(info, data.copyOfRange(start, next))
                    start = next
                    rubbish = 0
                    continue
                }
            }
            start++
            rubbish++
        }
    }

    private fun fits(info: FrameHeader.Info, at: Int): Boolean {
        if (Id3.startsAt(data, at)) return true
        val next = FrameHeader.read(data, at) ?: return false
        return next.format.codec == info.format.codec && next.format.rate == info.format.rate
    }

    /** False if more of the tag has to come. A long tag has a picture, which nobody needs here. */
    private fun readTag(): Boolean {
        val n = minOf(tagLeft, end - start)
        tagBytes.write(data, start, minOf(n, TAG_LIMIT - tagBytes.size()))
        start += n
        tagLeft -= n
        if (tagLeft > 0) return false
        val whole = tagBytes.toByteArray()
        tagBytes.reset()
        tag(whole)
        return true
    }

    private companion object {
        const val TAG_LIMIT = 65_536

        /** No picture needs that much. What claims to be longer is no tag. */
        const val LONGEST_TAG = 20_000_000
    }
}
