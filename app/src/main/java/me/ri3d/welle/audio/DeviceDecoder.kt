package me.ri3d.welle.audio

import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer

/** The decoders Android has. What came of trying them is remembered for as long as the app runs. */
internal class DeviceDecoders : Decoders {
    private val lineups = HashMap<Format, Lineup>()

    override fun lineup(format: Format): Lineup = synchronized(lineups) {
        lineups.getOrPut(format) { Lineup(choices(format, all())) }
    }

    override fun start(choice: Choice, format: Format, frame: ByteArray): Decoder = DeviceDecoder(choice, format, frame)

    @Suppress("DEPRECATION") // The list that replaces it is missing before Android 5.
    private fun all() = (0 until MediaCodecList.getCodecCount())
        .map(MediaCodecList::getCodecInfoAt)
        .filter { !it.isEncoder }
        .map { it.name to it.supportedTypes.toList() }

    companion object {
        /** Which of the decoders, given by their names and types, may be able to play a format. */
        fun choices(format: Format, all: List<Pair<String, List<String>>>): List<Choice> {
            fun of(type: String) = all.mapNotNull { (name, types) ->
                types.firstOrNull { it.equals(type, ignoreCase = true) }?.let { Choice(name, it) }
            }
            return when (format.codec) {
                Codec.MP3 -> of("audio/mpeg").sortedByDescending(::isOfAndroid)
                Codec.AAC -> of("audio/mp4a-latm").sortedByDescending(::isOfAndroid)
                // Frames of 960 samples are rare outside of the radio, so few others know them.
                Codec.AAC_960 -> of("audio/mp4a-latm").sortedByDescending(::isOfAndroid)
                    .flatMap { if (format.sbr) listOf(it, it.copy(explicit = false)) else listOf(it) }
                // Some decoders of car radios take Layer II for MP3, and the ones of Android never do.
                Codec.MP2 -> of("audio/mpeg-l2") + of("audio/mp2") + of("audio/mpeg").filterNot(::isOfAndroid)
            }
        }

        /** Those in software, which are the same on every device. */
        private fun isOfAndroid(choice: Choice) = choice.name.startsWith("OMX.google.") || choice.name.startsWith("c2.android.")
    }
}

/** A decoder of Android, called step by step. It throws when Android does, and lets go of everything before if it cannot even start. */
internal class DeviceDecoder(choice: Choice, format: Format, frame: ByteArray) : Decoder {
    private val codec = MediaCodec.createByCodecName(choice.name)
    private val info = MediaCodec.BufferInfo()
    private val hasHeader = format.codec == Codec.AAC

    /** The place for the next frame, or -1 while there is none. */
    private var free = -1
    private var rate = 0
    private var channels = 0

    // Before Android 5 all buffers are given out at once.
    private var inputs = emptyArray<ByteBuffer>()
    private var outputs = emptyArray<ShortBuffer>()

    init {
        try {
            val media = MediaFormat.createAudioFormat(choice.mime, format.rate, format.channels)
            val config = when (format.codec) {
                Codec.AAC_960 -> AacConfig.dab(format, choice.explicit)
                Codec.AAC -> AacConfig.adts(frame, format)
                else -> null
            }
            if (config != null) {
                media.setByteBuffer("csd-0", ByteBuffer.wrap(config))
                media.setInteger("aac-max-output-channel_count", 2)
            }
            codec.configure(media, null, null, 0)
            codec.start()
            if (Build.VERSION.SDK_INT < 21) {
                @Suppress("DEPRECATION")
                inputs = codec.inputBuffers
                renewOutputs()
            }
        } catch (e: Exception) {
            codec.release()
            throw e
        }
    }

    override fun put(frame: ByteArray, size: Int, clockUs: Long): Boolean {
        if (free < 0) free = codec.dequeueInputBuffer(0)
        if (free < 0) return false
        val buffer = (if (Build.VERSION.SDK_INT < 21) inputs[free] else codec.getInputBuffer(free)) ?: return false
        buffer.clear()
        // Nine bytes when the header has a checksum.
        val from = if (!hasHeader) 0 else if (frame[1].toInt() and 1 == 0) 9 else 7
        // A frame without anything in it or one that is too large cannot be right. It is left out.
        if (size - from !in 1..buffer.remaining()) return true
        buffer.put(frame, from, size - from)
        codec.queueInputBuffer(free, 0, size - from, clockUs, 0)
        free = -1
        return true
    }

    @Suppress("DEPRECATION") // Android tells of other buffers only before 5.
    override fun take(into: Block, patienceMs: Long): Boolean {
        while (true) {
            val i = codec.dequeueOutputBuffer(info, patienceMs * 1000)
            when {
                i >= 0 -> {
                    read(i, into)
                    codec.releaseOutputBuffer(i, false)
                    return true
                }
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> adapt()
                i == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED -> if (Build.VERSION.SDK_INT < 21) renewOutputs()
                else -> return false
            }
        }
    }

    private fun read(i: Int, into: Block) {
        if (rate == 0) adapt()
        val sound = if (Build.VERSION.SDK_INT < 21) outputs[i] else shorts(codec.getOutputBuffer(i)!!)
        val samples = info.size / 2
        into.rate = rate
        into.frames = samples / channels
        into.clockUs = info.presentationTimeUs
        into.reserve(maxOf(into.frames, (samples + 1) / 2))
        sound.clear()
        sound.position(info.offset / 2)
        sound.get(into.pcm, 0, samples)
        into.arrange(channels)
    }

    private fun adapt() {
        val format = codec.outputFormat
        rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        check(rate > 0 && channels > 0) { "Strange sound: $format" }
        check(!format.containsKey("pcm-encoding") || format.getInteger("pcm-encoding") == 2) { "Not 16 bit: $format" }
    }

    @Suppress("DEPRECATION")
    private fun renewOutputs() {
        outputs = Array(codec.outputBuffers.size) { shorts(codec.outputBuffers[it]) }
    }

    private fun shorts(bytes: ByteBuffer): ShortBuffer {
        bytes.clear()
        return bytes.order(ByteOrder.nativeOrder()).asShortBuffer()
    }

    override fun release() = codec.release()
}
