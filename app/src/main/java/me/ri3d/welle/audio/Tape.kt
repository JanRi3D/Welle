package me.ri3d.welle.audio

/**
 * The last minutes of a programme, packed as they came, with its texts and slides on the same time line.
 * Times are microseconds of sound since the tape began. One thread writes while others read.
 *
 * Frames lie one after the other in large pieces, each behind its length: an object for every frame would
 * keep the garbage collector busy for hours. When the tape is full, its oldest piece is used again.
 *
 * It holds [limitUs] of sound and one or two pieces more, or as much as [limitBytes] allow.
 */
internal class Tape(@Volatile var limitUs: Long, private val limitBytes: Int) : Sink {
    /** All frames of a piece have the same format. */
    private class Piece(val data: ByteArray, val format: Format, val startUs: Long) {
        val frameUs = format.frameUs
        var used = 0
        var frames = 0

        fun sizeAt(at: Int) = (data[at].toInt() and 0xff shl 8) or (data[at + 1].toInt() and 0xff)
    }

    private class Mark<T>(val timeUs: Long, val what: T)

    /** A place on the tape, and the frame that was last read there. The array is used again for the next one. */
    class Reader {
        internal var piece = 0L
        internal var index = 0
        internal var at = 0

        var frame = ByteArray(2048)
            internal set
        var size = 0
            internal set
        var timeUs = 0L
            internal set
        var format: Format? = null
            internal set
    }

    private val pieces = ArrayDeque<Piece>()
    private val texts = ArrayDeque<Mark<RadioText>>()
    private val slides = ArrayDeque<Mark<Slide>>()
    private var slideBytes = 0

    /** How many pieces were thrown away, which makes it the number of the first one. */
    private var gone = 0L
    private var spare: ByteArray? = null
    private var format: Format? = null

    /** False while everything that comes is ignored. */
    @Volatile
    var isRecording = true

    /** Where the newest frame ends. */
    @Volatile
    var endUs = 0L
        private set

    /** Where the oldest frame begins. */
    @Volatile
    var oldestUs = 0L
        private set

    // Writing

    override fun format(format: Format) = synchronized(this) {
        this.format = format
    }

    override fun frame(data: ByteArray) = synchronized(this) {
        val format = format
        if (!isRecording || format == null || data.isEmpty() || data.size > PIECE - 2) return
        val last = pieces.lastOrNull()
        val fits = last != null && last.format == format && last.used + 2 + data.size <= PIECE
        val piece = (if (fits) last else begin(format)) ?: return
        piece.data[piece.used] = (data.size shr 8).toByte()
        piece.data[piece.used + 1] = data.size.toByte()
        System.arraycopy(data, 0, piece.data, piece.used + 2, data.size)
        piece.used += 2 + data.size
        piece.frames++
        endUs = piece.startUs + piece.frames * piece.frameUs
    }

    override fun text(text: RadioText) = synchronized(this) {
        if (isRecording && texts.lastOrNull()?.what != text) texts.mark(text)
    }

    override fun slide(slide: Slide) = synchronized(this) {
        if (!isRecording || slides.lastOrNull()?.what == slide) return
        // Stations send the same few slides again and again; each of them is kept only once.
        val known = slides.firstOrNull { it.what == slide }?.what
        if (known == null) slideBytes += slide.data.size
        slides.mark(known ?: slide)
    }

    private fun <T> ArrayDeque<Mark<T>>.mark(what: T) = addLast(Mark(endUs, what))

    private fun begin(format: Format): Piece? {
        while (isOver) drop()
        if (spare == null) try {
            spare = ByteArray(PIECE)
        } catch (e: OutOfMemoryError) {
            // The rest of the app needs the memory more than the listener needs the oldest seconds.
            if (pieces.isNotEmpty()) drop()
        }
        val data = spare ?: return null
        spare = null
        return Piece(data, format, endUs).also(pieces::addLast)
    }

    /** The next piece pushes the oldest one out. */
    private val isOver
        get() = pieces.size > 1 &&
            (endUs - pieces[1].startUs >= limitUs || (pieces.size + 1) * PIECE + slideBytes > limitBytes)

    private fun drop() {
        spare = pieces.removeFirst().data
        gone++
        oldestUs = pieces.firstOrNull()?.startUs ?: endUs
        // The last text before the oldest frame still belongs to it.
        while (texts.size > 1 && texts[1].timeUs <= oldestUs) texts.removeFirst()
        while (slides.size > 1 && slides[1].timeUs <= oldestUs) {
            val slide = slides.removeFirst().what
            if (slides.none { it.what == slide }) slideBytes -= slide.data.size
        }
    }

    /** Throws away what is older than a time, as far as whole pieces go. */
    fun forget(beforeUs: Long) = synchronized(this) {
        while (pieces.size > 1 && pieces[1].startUs <= beforeUs) drop()
    }

    /** Throws everything away and records nothing any more. */
    fun close() = synchronized(this) {
        isRecording = false
        while (pieces.isNotEmpty()) drop()
        spare = null
        texts.clear()
        slides.clear()
    }

    /** The tape is full, and what comes next pushes out the sound at a time, if it is still there at all. */
    fun isFullAt(timeUs: Long): Boolean = synchronized(this) {
        timeUs < oldestUs || isOver && timeUs < pieces[1].startUs
    }

    // Reading

    /**
     * Moves a reader to the frame that sounds at a time, or as near as there is one; with [earlierUs] to one that
     * is so much earlier, unless the format was another one then.
     */
    fun seek(reader: Reader, timeUs: Long, earlierUs: Long = 0) = synchronized(this) {
        val fromUs = timeUs - earlierUs
        var i = pieces.lastIndex
        while (i > 0 && pieces[i].startUs > timeUs) i--
        while (i > 0 && pieces[i].startUs > fromUs && pieces[i - 1].format == pieces[i].format) i--
        reader.enter(gone + maxOf(i, 0))
        val piece = pieces.getOrNull(i) ?: return
        val index = ((fromUs - piece.startUs) / piece.frameUs).coerceIn(0L, piece.frames.toLong()).toInt()
        while (reader.index < index) reader.step(piece)
    }

    /**
     * Reads the frame where the reader stands and moves it on; false at the end of the tape. A reader whose
     * place was thrown away goes on at the oldest frame.
     */
    fun read(reader: Reader): Boolean = synchronized(this) {
        if (reader.piece < gone) reader.enter(gone)
        var piece = pieces.getOrNull((reader.piece - gone).toInt()) ?: return false
        while (reader.at >= piece.used) {
            // The writer may go on in the last piece, so the reader stays there until there is another one.
            if (piece === pieces.last()) return false
            reader.enter(reader.piece + 1)
            piece = pieces[(reader.piece - gone).toInt()]
        }
        val size = piece.sizeAt(reader.at)
        if (size > reader.frame.size) reader.frame = ByteArray(size)
        System.arraycopy(piece.data, reader.at + 2, reader.frame, 0, size)
        reader.size = size
        reader.format = piece.format
        reader.timeUs = piece.startUs + reader.index * piece.frameUs
        reader.step(piece)
        true
    }

    private fun Reader.enter(piece: Long) {
        this.piece = piece
        index = 0
        at = 0
    }

    private fun Reader.step(piece: Piece) {
        at += 2 + piece.sizeAt(at)
        index++
    }

    fun textAt(timeUs: Long): RadioText? = synchronized(this) { texts.at(timeUs) }

    fun slideAt(timeUs: Long): Slide? = synchronized(this) { slides.at(timeUs) }

    fun formatAt(timeUs: Long): Format? = synchronized(this) {
        (pieces.lastOrNull { it.startUs <= timeUs } ?: pieces.firstOrNull())?.format
    }

    private fun <T> ArrayDeque<Mark<T>>.at(timeUs: Long): T? = lastOrNull { it.timeUs <= timeUs }?.what

    companion object {
        /** Bytes of a piece: two seconds of a good web station, eight of a small DAB+ one. */
        const val PIECE = 32 * 1024
    }
}
