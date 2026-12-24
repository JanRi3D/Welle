package me.ri3d.welle.audio

import java.util.concurrent.CountDownLatch
import kotlin.math.abs

/** Decoders with all the faults that were ever seen. The sound of a frame is its number, for as long as the frame lasts. */
internal class FakeDecoders : Decoders {
    var names = listOf("good")
    var breaks = emptySet<Int>()
    var dead = false
    var started = 0
    var released = 0
    val frames = ArrayList<Int>()

    /** Lets those go on that hang. */
    val freedom = CountDownLatch(1)
    private val lineups = HashMap<Format, Lineup>()

    fun reset() {
        lineups.clear()
        started = 0
        released = 0
    }

    override fun lineup(format: Format) = lineups.getOrPut(format) { Lineup(names.map { Choice(it, "audio/test") }) }

    override fun start(choice: Choice, format: Format, frame: ByteArray): Decoder {
        if (choice.name == "throws at start" || dead) throw IllegalStateException("start")
        started++
        return Fake(choice.name, format)
    }

    private inner class Fake(private val name: String, private val format: Format) : Decoder {
        private val waiting = ArrayDeque<Pair<Int, Long>>()
        private var hasFailed = false
        private var asked = 0

        override fun put(frame: ByteArray, size: Int, clockUs: Long): Boolean {
            check(!hasFailed) { "used after a failure" }
            if (name == "refuses" || waiting.size >= 4 && name != "mute") return false
            val number = (frame[0].toInt() and 0xff shl 8) or (frame[1].toInt() and 0xff)
            frames += number
            waiting += number to clockUs
            return true
        }

        override fun take(into: Block, patienceMs: Long): Boolean {
            check(!hasFailed) { "used after a failure" }
            if (name == "hangs") freedom.await()
            if (name == "mute" || waiting.isEmpty() || name == "slow" && asked++ % 3 != 2) return false
            val (number, clockUs) = waiting.first()
            if (dead || number in breaks || name == "throws at once") {
                hasFailed = true
                throw IllegalStateException("broken frame $number")
            }
            waiting.removeFirst()
            into.rate = format.rate
            into.clockUs = clockUs
            into.frames = (format.frameUs * format.rate / 1_000_000).toInt()
            into.reserve(into.frames)
            into.pcm.fill(if (name == "silent") 0 else number.toShort(), 0, 2 * into.frames)
            return true
        }

        override fun release() {
            released++
        }
    }

    companion object {
        fun frame(number: Int) = ByteArray(200).also {
            it[0] = (number shr 8).toByte()
            it[1] = number.toByte()
        }
    }
}

/** Like an AudioTrack: begins only when it is full for the first time, and takes no more than fits. */
internal class FakeSpeaker(override val rate: Int, override val size: Int, private val now: () -> Long) : Speaker {
    val heard = ArrayList<Int>()
    private val waiting = ShortArray(size)
    private var written = 0L
    private var done = 0L
    private var isRunning = false
    private var isPrimed = false
    private var since = now()
    private var rest = 0L
    var gain = 1f
    var isDead = false
    var isStuck = false
    var isReleased = false
    val steps = ArrayList<Float>()

    fun advance() {
        val passed = now() - since
        since = now()
        if (!isRunning || !isPrimed || isStuck || isDead) return
        rest += passed * rate
        val frames = minOf(rest / 1000, written - done)
        rest = if (written - done > rest / 1000) rest % 1000 else 0
        for (i in done until done + frames) {
            val number = waiting[(i % size).toInt()].toInt()
            if (heard.lastOrNull() != number) heard += number
        }
        done += frames
    }

    override val played: Long
        get() {
            check(!isDead) { "dead" }
            advance()
            return done
        }
    override val lag get() = 0

    override fun gain(gain: Float) {
        steps += abs(gain - this.gain)
        this.gain = gain
    }

    override fun play() {
        check(!isReleased)
        advance()
        isRunning = true
    }

    override fun pause() {
        advance()
        isRunning = false
    }

    override fun finish() = Unit

    override fun write(pcm: ShortArray, from: Int, frames: Int): Int {
        check(!isReleased)
        if (isDead) return -6
        advance()
        val room = minOf(frames, (size - (written - done)).toInt())
        for (i in 0 until room) waiting[((written + i) % size).toInt()] = pcm[2 * (from + i)]
        written += room
        if (written - done == size.toLong()) isPrimed = true
        return room
    }

    override fun release() {
        advance()
        check(!isReleased)
        isReleased = true
    }
}
