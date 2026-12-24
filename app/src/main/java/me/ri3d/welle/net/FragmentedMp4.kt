package me.ri3d.welle.net

/**
 * Takes the sound out of fragmented MP4. The frames have no headers in there, so each gets the ADTS header
 * that it would have in any other stream.
 */
internal class FragmentedMp4(private val sound: (ByteArray) -> Unit) {
    private var data = ByteArray(65_536)
    private var end = 0

    /** Where [data] begins in the file, and where the next box does. */
    private var position = 0L
    private var nextBox = 0L

    /** The frames that a box has announced, as places in the file. */
    private val places = ArrayList<Place>()
    private var nextPlace = 0

    /** All the frames of the fragment, also those of other tracks. */
    private var announced = 0

    private var track: Track? = null
    private var isDamaged = false

    /** The size of the frames by track, for boxes that name none. */
    private val usualSizes = HashMap<Int, Int>()

    /** There is no sound in this file, or of a kind that ADTS has no header for. */
    var isForeign = false
        private set

    /** The programme has explicitly said that it is AAC+. */
    val isPlus get() = track?.config?.plus == true

    /** A new file begins, or a part of one at [from]. */
    fun begin(from: Long = 0) {
        end = 0
        position = from
        nextBox = from
        places.clear()
        nextPlace = 0
        isDamaged = false
    }

    /** Nothing more comes out of a file that turns out to be damaged. */
    fun add(bytes: ByteArray, from: Int = 0, count: Int = bytes.size) {
        if (isDamaged) return
        if (end + count > data.size) data = data.copyOf((end + count) * 2)
        System.arraycopy(bytes, from, data, end, count)
        end += count
        while (true) {
            val place = places.getOrNull(nextPlace)
            val isRead = if (place != null && place.at < nextBox) readFrame(place) else try {
                readBox()
            } catch (e: RuntimeException) { // sizes that lead out of the file
                isDamaged = true
                end = 0
                false
            }
            if (!isRead) return
        }
    }

    private fun readFrame(place: Place): Boolean {
        forget(place.at)
        if (place.at >= position) {
            if (!has(place.at, place.size)) return false
            val at = (place.at - position).toInt()
            track?.config?.header(place.size)?.let { sound(it + data.copyOfRange(at, at + place.size)) }
        }
        nextPlace++
        return true
    }

    private fun readBox(): Boolean {
        forget(nextBox)
        if (!has(nextBox, 16) && !(has(nextBox, 8) && int(0) != 1)) return false
        val size = when (val short = int(0).toLong() and 0xffffffffL) {
            0L -> Long.MAX_VALUE / 2 - nextBox // to the end of the file
            1L -> long(8)
            else -> short
        }
        if (size < 8) throw IllegalStateException("A damaged box")
        val type = int(4)
        if (type == MOOV || type == MOOF) {
            if (size > LARGEST) throw IllegalStateException("A box that is too large")
            if (!has(nextBox, size.toInt())) return false
            if (type == MOOV) readTracks(8, size.toInt()) else readFragment(8, size.toInt())
        }
        nextBox += size
        return true
    }

    private fun has(at: Long, count: Int) = position <= at && at + count <= position + end

    /** Drops what lies before a place in the file. */
    private fun forget(before: Long) {
        val n = (before - position).coerceIn(0, end.toLong()).toInt()
        if (n == 0) return
        System.arraycopy(data, n, data, 0, end - n)
        end -= n
        position += n
    }

    // The start of the file: which track is the sound, and how it is packed

    private fun readTracks(from: Int, to: Int) {
        val found = ArrayList<Track>()
        boxes(from, to) { type, at, end ->
            when (type) {
                TRAK -> track(at, end)?.let { found += it }
                MVEX -> boxes(at, end) { inner, there, _ -> if (inner == TREX) usualSizes[int(there + 4)] = int(there + 16) }
            }
        }
        track = found.firstOrNull { it.config != null }
        isForeign = track == null
    }

    private fun track(from: Int, to: Int): Track? {
        var id = 0
        var isSound = false
        var config: Config? = null
        fun look(from: Int, to: Int): Unit = boxes(from, to) { type, at, end ->
            when (type) {
                TKHD -> id = int(at + if (data[at].toInt() == 1) 20 else 12)
                HDLR -> isSound = int(at + 8) == SOUN
                MDIA, MINF, STBL -> look(at, end)
                STSD -> boxes(at + 8, end) { kind, there, over ->
                    if (kind == MP4A) boxes(there + 28, over) { inner, here, last -> if (inner == ESDS) config = config(here + 4, last) }
                }
            }
        }
        look(from, to)
        return if (isSound) Track(id, config) else null
    }

    /** Finds what the decoder has to know in a nest of descriptions. */
    private fun config(from: Int, to: Int): Config? {
        var at = from
        while (at + 2 <= to) {
            val tag = data[at++].toInt()
            var size = 0
            do {
                val part = data[at++].toInt()
                size = (size shl 7) or (part and 0x7f)
            } while (part < 0)
            when (tag) {
                3 -> { // the stream, with up to three more things in front of its description
                    val flags = data[at + 2].toInt()
                    at += 3
                    if (flags and 0x80 != 0) at += 2
                    if (flags and 0x40 != 0) at += 1 + (data[at].toInt() and 0xff)
                    if (flags and 0x20 != 0) at += 2
                }
                4 -> at += 13
                5 -> return Config.read(data, at, minOf(at + size, to))
                else -> at += size
            }
        }
        return null
    }

    // A fragment: where its frames lie

    private fun readFragment(from: Int, to: Int) {
        places.clear()
        nextPlace = 0
        announced = 0
        val fragment = nextBox
        var after = fragment
        boxes(from, to) { type, at, end ->
            if (type == TRAF) after = readRuns(at, end, fragment, after)
        }
    }

    /** Gives back where the bytes of these runs end. */
    private fun readRuns(from: Int, to: Int, fragment: Long, before: Long): Long {
        var isOurs = false
        var base = before
        var usual = usualSizes[track?.id] ?: 0
        var next = before
        boxes(from, to) { type, at, _ ->
            val flags = int(at) and 0xffffff
            var there = at + 4
            when (type) {
                TFHD -> {
                    isOurs = int(there) == track?.id
                    there += 4
                    if (flags and 0x20000 != 0) base = fragment
                    if (flags and 1 != 0) base = long(there).also { there += 8 }
                    if (flags and 2 != 0) there += 4
                    if (flags and 8 != 0) there += 4
                    if (flags and 0x10 != 0) usual = int(there)
                    next = base
                }
                TRUN -> {
                    val count = int(there)
                    if (count !in 0..MOST - announced) throw IllegalStateException("A damaged fragment")
                    announced += count
                    there += 4
                    if (flags and 1 != 0) next = base + int(there).also { there += 4 }
                    if (flags and 4 != 0) there += 4
                    repeat(count) {
                        if (flags and 0x100 != 0) there += 4
                        val size = if (flags and 0x200 != 0) int(there).also { there += 4 } else usual
                        if (flags and 0x400 != 0) there += 4
                        if (flags and 0x800 != 0) there += 4
                        if (size < 0 || size > LARGEST) throw IllegalStateException("A damaged fragment")
                        if (isOurs && size > 0) places += Place(next, size)
                        next += size
                    }
                }
            }
        }
        return next
    }

    /** Walks the boxes between two places in [data]. */
    private inline fun boxes(from: Int, to: Int, take: (type: Int, from: Int, to: Int) -> Unit) {
        var at = from
        while (at + 8 <= to) {
            val size = int(at)
            if (size < 8 || size > to - at) return
            take(int(at + 4), at + 8, at + size)
            at += size
        }
    }

    private fun int(at: Int) = (0..3).fold(0) { sum, i -> (sum shl 8) or (data[at + i].toInt() and 0xff) }
    private fun long(at: Int) = (int(at).toLong() shl 32) or (int(at + 4).toLong() and 0xffffffffL)

    private class Track(val id: Int, val config: Config?)
    private class Place(val at: Long, val size: Int)

    /** How the frames of a track are packed. */
    private class Config(private val profile: Int, private val rate: Int, private val channels: Int, val plus: Boolean) {
        /** Null for a frame that is longer than a header can tell. */
        fun header(size: Int): ByteArray? {
            val all = size + 7
            return if (all > 0x1fff) null else byteArrayOf(
                0xff.toByte(),
                0xf1.toByte(),
                (profile shl 6 or (rate shl 2) or (channels shr 2)).toByte(),
                (channels and 3 shl 6 or (all shr 11)).toByte(),
                (all shr 3).toByte(),
                (all and 7 shl 5 or 0x1f).toByte(),
                0xfc.toByte(),
            )
        }

        companion object {
            private val rates = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)

            /** Null for kinds of AAC that ADTS cannot name. */
            fun read(data: ByteArray, from: Int, to: Int): Config? {
                var bit = from * 8
                fun bits(count: Int): Int {
                    var value = 0
                    repeat(count) {
                        val byte = if (bit shr 3 < to) data[bit shr 3].toInt() else 0
                        value = (value shl 1) or (byte shr (7 - (bit and 7)) and 1)
                        bit++
                    }
                    return value
                }
                fun kind() = bits(5).let { if (it == 31) 32 + bits(6) else it }
                fun rate() = bits(4).let { if (it == 15) rates.indexOf(bits(24)) else it }

                var kind = kind()
                val rate = rate()
                val channels = bits(4)
                val plus = kind == 5 || kind == 29
                if (plus) {
                    rate()
                    kind = kind()
                }
                val isShort = bits(1) == 1 // 960 samples in a frame instead of 1024
                return if (kind in 1..4 && rate in rates.indices && channels in 1..7 && !isShort) Config(kind - 1, rate, channels, plus) else null
            }
        }
    }

    private companion object {
        const val LARGEST = 4_000_000

        /** So many frames are half an hour. */
        const val MOST = 100_000

        fun type(name: String) = name.fold(0) { sum, c -> (sum shl 8) or c.code }
        val MOOV = type("moov")
        val MOOF = type("moof")
        val TRAK = type("trak")
        val TKHD = type("tkhd")
        val MDIA = type("mdia")
        val HDLR = type("hdlr")
        val SOUN = type("soun")
        val MINF = type("minf")
        val STBL = type("stbl")
        val STSD = type("stsd")
        val MP4A = type("mp4a")
        val ESDS = type("esds")
        val MVEX = type("mvex")
        val TREX = type("trex")
        val TRAF = type("traf")
        val TFHD = type("tfhd")
        val TRUN = type("trun")
    }
}
