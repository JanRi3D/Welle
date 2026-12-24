package me.ri3d.welle.audio

import android.content.Context
import android.os.Process
import android.util.Log
import me.ri3d.welle.data.Loop
import java.util.concurrent.locks.LockSupport
import kotlin.math.max
import kotlin.math.min

/**
 * The player of the app. What comes is kept on a [Tape] and played by a [Deck], which has a thread of its own: the
 * calls here only leave orders for it.
 */
class TapePlayer internal constructor(
    private val loop: Loop,
    private val decoders: Decoders,
    private val makeSpeaker: (rate: Int, bufferMs: Int) -> Speaker?,
    private val keepAwake: (Boolean) -> Unit,
) : Player {
    constructor(context: Context, loop: Loop) :
        this(loop, DeviceDecoders(), TrackSpeaker::open, Wakefulness(context)::set)

    private val levels = Levels()
    private var main: Programme? = null
    private var extra: Programme? = null

    /** Fills [main]. */
    private var source: Splicer? = null

    /** The one that is heard, unless it is paused. */
    @Volatile
    private var audible: Programme? = null

    private var worker: Worker? = null

    /** Those that did not come back from a call to Android. */
    private val lost = ArrayList<Worker>()
    private var stopWatch: (() -> Unit)? = null

    override var listener: Player.Listener? = null

    @Volatile
    override var volume = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
            worker?.wake()
        }

    override var evenVolume by levels::evenVolume
    override var lessNoise by levels::lessNoise

    override val behind get() = if (extra == null) main?.behind ?: 0 else 0
    override val kept get() = if (extra == null) main?.kept ?: 0 else 0
    override val isFull get() = extra == null && main?.isFull ?: false

    override fun open(keepSeconds: Int, reserveMs: Int): Sink {
        extra?.tape?.close()
        extra = null
        main?.tape?.close()
        val programme = programme(min(MOST_BYTES, Runtime.getRuntime().maxMemory() / 4), keepSeconds, reserveMs)
        main = programme
        order()
        return sourceOf(programme)
    }

    override fun goOn(reserveMs: Int): Sink {
        val programme = checkNotNull(main) { "There is nothing to go on with" }
        source?.close()
        programme.changeSource(reserveUs(reserveMs))
        return sourceOf(programme)
    }

    override fun keep(seconds: Int) = order { keep(seconds) }

    private fun sourceOf(programme: Programme) = Splicer(programme.tape) { loop.now }.also { source = it }

    override fun close() {
        extra?.tape?.close()
        extra = null
        main?.tape?.close()
        main = null
        source = null
        order()
    }

    override fun interlude(reserveMs: Int): Sink {
        extra?.tape?.close()
        main?.tape?.isRecording = false
        val programme = programme(INTERLUDE_BYTES, 0, reserveMs)
        extra = programme
        order()
        return Splicer(programme.tape) { loop.now }
    }

    override fun endInterlude() {
        val programme = extra ?: return
        programme.tape.close()
        extra = null
        main?.resume()
        order()
    }

    override fun pause() = order { pause() }
    override fun play() = order { play() }
    override fun back(seconds: Int) = order { back(seconds) }
    override fun live() = order { live() }

    override fun spectrum(into: FloatArray): Boolean {
        val worker = worker
        if (worker != null) return worker.spectrum.read(into)
        into.fill(0f)
        return false
    }

    private fun programme(bytes: Long, keepSeconds: Int, reserveMs: Int): Programme {
        val tape = Tape(Long.MAX_VALUE, bytes.toInt())
        return Programme(tape, keepSeconds, reserveUs(reserveMs)) { loop.now }
    }

    private fun reserveUs(reserveMs: Int) = max(reserveMs, LEAST_RESERVE) * 1000L

    private fun order(what: Programme.() -> Unit = {}) {
        main?.what()
        audible = extra ?: main
        worker?.wake()
        stopWatch?.invoke()
        watch()
    }

    /** Looks after the thread from time to time while something is open. */
    private fun watch() {
        stopWatch = null
        keepAwake(audible != null && !isFull)
        if (audible == null) return
        lost.removeAll { !it.isAlive }
        val worker = worker
        if (worker != null && worker.isLost) {
            Log.w("Welle", "The player hangs and starts anew")
            worker.dismiss()
            lost += worker
            this.worker = null
            // It cannot tell that itself.
            val isHopeless = lost.size >= MOST_LOST
            loop.post { if (isHopeless) listener?.undecodable() else listener?.sounding(false) }
        }
        // When so many of them hang, one more would not play either.
        if (this.worker == null && lost.size < MOST_LOST) this.worker = Worker().also(Thread::start)
        stopWatch = loop.later(WATCH, ::watch)
    }

    /** The thread that plays. It sleeps while there is nothing to do. */
    private inner class Worker : Thread("Player") {
        private val unpacker = Unpacker(decoders) { loop.now }
        val spectrum = Spectrum { loop.now }
        private val deck = Deck(unpacker, levels, spectrum, makeSpeaker, { loop.now }, { sleep(it) }, ::tell)

        /** When it began what it does now, or 0 while it sleeps. */
        @Volatile
        private var since = 0L

        @Volatile
        private var isDismissed = false

        init {
            isDaemon = true
        }

        val isLost get() = since.let { it != 0L && loop.now - it > LOST }

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            while (true) {
                since = max(loop.now, 1)
                val wait = work()
                since = 0
                if (isDismissed && !deck.hasOrders) return
                if (wait == Deck.FOREVER) LockSupport.park(this) else LockSupport.parkNanos(this, wait * 1_000_000)
            }
        }

        private fun work(): Long = try {
            deck.hasOrders = false
            deck.step(if (isDismissed) null else audible, volume)
        } catch (e: OutOfMemoryError) {
            Log.w("Welle", "The player has no memory left")
            deck.step(null, 0f)
            1000
        }

        fun wake() {
            deck.hasOrders = true
            LockSupport.unpark(this)
        }

        /** Lets go of everything and ends as soon as it can. */
        fun dismiss() {
            unpacker.blame()
            isDismissed = true
            wake()
        }

        private fun tell(programme: Programme, news: (Player.Listener) -> Unit) = loop.post {
            if (worker === this && audible === programme) listener?.let(news)
        }
    }

    private companion object {
        /** Half an hour of a good DAB+ station, ten minutes of a very good web station. */
        const val MOST_BYTES = 24L * 1024 * 1024
        const val INTERLUDE_BYTES = 2L * 1024 * 1024

        /** With less than this many ms the sound would run dry between two portions of a station. */
        const val LEAST_RESERVE = 300

        /** How often to look after the thread, in ms. */
        const val WATCH = 5000L

        /** No call to Android takes so long if it ever returns. */
        const val LOST = 10_000L
        const val MOST_LOST = 4
    }
}
