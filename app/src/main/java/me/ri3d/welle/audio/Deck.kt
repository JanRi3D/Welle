package me.ri3d.welle.audio

import android.util.Log
import kotlin.math.max
import kotlin.math.min

/**
 * Plays a [Programme]: has its tape unpacked, keeps the speaker supplied, and watches what is really heard.
 *
 * It belongs to one thread, which calls [step] again and again. All the time it takes is there, too, so that a
 * test can play for hours in a moment.
 */
internal class Deck(
    private val unpacker: Unpacker,
    private val levels: Levels,
    private val spectrum: Spectrum,
    private val makeSpeaker: (rate: Int, bufferMs: Int) -> Speaker?,
    private val now: () -> Long,
    private val rest: (Long) -> Unit,
    private val tell: (Programme, (Player.Listener) -> Unit) -> Unit,
) {
    private enum class State {
        /** The reserve is not there yet. */
        FILLING,

        /** It is, but the speaker wants to be full before it begins. */
        STARTING,
        SOUNDING,
    }

    private var programme: Programme? = null
    private var jump = 0
    private var state = State.FILLING

    /** Since when the speaker is being filled. */
    private var startingAt = 0L

    /** The programme has just begun, or it ran dry. */
    private var isFresh = true

    private val varispeed = Varispeed()
    private val drift = Drift()
    private var wasLive = true
    private var changes = 0
    private var excessAt = 0L

    /** What came out of the decoder, and what goes to the speaker; [used] frames of that are already there. */
    private val block = Block()
    private val sound = Block()
    private var used = 0

    private var speaker: Speaker? = null
    private val marks = Marks()
    private var written = 0L
    private var played = 0L
    private var movedAt = 0L
    private var isRunning = false

    /** Something was played since the last start. */
    private var hasMoved = false

    /** It took less than it was offered, so it is full before it begins. */
    private var isStuffed = false
    private var gain = 0f
    private var glidedAt = 0L
    private var finishedAt = 0L
    private var retryAt = 0L

    /** So many times in a row there was no speaker to be had. */
    private var misses = 0

    // What the listener knows.
    private var hasTold = false
    private var toldText: RadioText? = null
    private var toldSlide: Slide? = null
    private var toldFormat: Format? = null
    private var toldSounding = false
    private var toldUndecodable = false
    private var toldPercent = -1
    private var toldPercentAt = 0L

    /** Set from any thread when something changed, so that a long step ends early. */
    @Volatile
    var hasOrders = false

    /** Does what is due. Returns after how many ms it has to be called again, or sooner when there are orders. */
    fun step(wanted: Programme?, volume: Float): Long {
        val wait = try {
            if (wanted !== programme) change(wanted)
            if (wanted == null) return FOREVER
            if (wanted.jumps != jump) load(wanted)
            wanted.trim()
            if (wanted.isPaused) hold(wanted) else run(wanted, volume)
        } catch (e: RuntimeException) {
            // An audio server that died, for example. It will be back.
            Log.w("Welle", "Speaker failed: $e")
            if (wanted == null) {
                letGo()
                unpacker.release()
                return FOREVER
            }
            restart(wanted)
        }
        tellPlace(wanted)
        return if (hasOrders) 0 else wait
    }

    private fun change(to: Programme?) {
        val old = programme
        programme = to
        hasTold = false
        toldText = null
        toldSlide = null
        toldFormat = null
        toldSounding = false
        toldUndecodable = false
        isFresh = true
        levels.restart()
        silence()
        // This is where the old one goes on when it was only set aside.
        if (old != null) measure(old)
        letGo()
        unpacker.release()
        if (to != null) load(to)
    }

    /** Gets ready to go on at another place. */
    private fun load(programme: Programme) {
        silence()
        letGo()
        jump = programme.jumps
        unpacker.load(programme.tape, programme.placeUs)
        used = 0
        sound.frames = 0
        levels.clear()
        varispeed.clear()
        state = State.FILLING
        toldPercent = -1
    }

    /** Starts anew where the sound broke off. */
    private fun restart(programme: Programme): Long {
        isRunning = false
        load(programme)
        retryAt = now() + RETRY
        return RETRY
    }

    private fun letGo() {
        val speaker = speaker ?: return
        this.speaker = null
        isRunning = false
        finishedAt = 0
        marks.clear()
        spectrum.stop()
        try {
            speaker.release()
        } catch (e: RuntimeException) {
            Log.w("Welle", "Speaker does not let go: $e")
        }
    }

    /** Fades out, which takes a moment, and stops. */
    private fun silence() {
        val speaker = speaker ?: return
        if (!isRunning) return
        isRunning = false
        spectrum.stop()
        try {
            val step = gain / 4
            while (gain > 0) {
                gain = if (gain > step * 1.5f) gain - step else 0f
                speaker.gain(gain)
                rest(GLIDE / 4)
            }
            speaker.pause()
        } catch (e: RuntimeException) {
            Log.w("Welle", "Speaker does not stop: $e")
        }
    }

    private fun hold(programme: Programme): Long {
        silence()
        measure(programme)
        startingAt = now()
        return IDLE
    }

    private fun run(programme: Programme, volume: Float): Long {
        measure(programme)
        if (hasStalled()) {
            Log.w("Welle", "Speaker stands still")
            return restart(programme)
        }
        pump(programme)
        if (unpacker.isUndecodable != toldUndecodable) {
            toldUndecodable = unpacker.isUndecodable
            if (toldUndecodable) tell(programme) { it.undecodable() }
        }
        when (state) {
            State.FILLING -> fill(programme)
            State.STARTING -> if (isFull() || isStarving()) start() else if (now() - startingAt > PATIENCE) tellSounding(programme, false)
            State.SOUNDING -> goOn(programme)
        }
        val isGliding = glide(if (isRunning && !isFading()) volume else 0f)
        return when {
            toldUndecodable -> 250
            isGliding || isRunning && !hasMoved -> 10
            state == State.FILLING -> 40
            state == State.STARTING -> if (speaker == null) 20 else 5
            isStarving() -> (leftMs() - FADE).coerceIn(10, 50)
            isFull() -> leftMs() / 4
            else -> 10
        }
    }

    // The way of the sound

    private fun pump(programme: Programme) {
        val until = now() + LONGEST
        while (!hasOrders && now() < until) {
            if (used == sound.frames) {
                if (!unpacker.next(block, if (unpacker.isAtEnd) 0 else 10)) return
                if (drift.excessUs > 0) leaveOut(programme) else excessAt = 0
                if (unpacker.hasTurned) levels.fade()
                levels.process(block)
                varispeed.run(block, sound, drift.turn)
                used = 0
            } else {
                val speaker = speakerFor(sound.rate, programme) ?: return
                val frames = min(room(speaker), sound.frames - used)
                if (frames <= 0) return
                if (used == 0) marks.add(written, sound.timeUs)
                val taken = speaker.write(sound.pcm, used, frames)
                if (taken < 0) throw IllegalStateException("Error $taken")
                spectrum.write(sound, used, taken)
                used += taken
                written += taken
                isStuffed = taken < frames
                if (isStuffed) return
            }
        }
    }

    private fun speakerFor(rate: Int, programme: Programme): Speaker? {
        speaker?.let { old ->
            if (old.rate == rate) return old
            // It cannot change its rate, so there has to be another one as soon as this one has said everything.
            if (isRunning && finishedAt == 0L) {
                old.finish()
                finishedAt = now() + leftMs() + LAST_WORDS
            }
            if (now() < finishedAt) return null
            letGo()
            // After it ran dry the reserve comes first, whatever the rate.
            if (state != State.FILLING) refill()
        }
        if (now() < retryAt) return null
        val bufferMs = min(BUFFER, programme.reserveUs / 1500).coerceAtLeast(120).toInt()
        val speaker = makeSpeaker(rate, bufferMs)
        if (speaker == null) {
            // The audio server has little memory, and takes its time to get it back from the speaker before.
            misses++
            retryAt = now() + RETRY / 4 * min(misses, 40)
            return null
        }
        misses = 0
        this.speaker = speaker
        written = 0
        played = 0
        isStuffed = false
        gain = 0f
        speaker.gain(0f)
        spectrum.begin(rate)
        return speaker
    }

    private fun room(speaker: Speaker): Int {
        val room = speaker.size - (written - played).toInt()
        // Some want more than they say before they begin.
        if (room <= 0 && isRunning && !hasMoved && now() - movedAt > 200) return speaker.rate / 100
        return room
    }

    /** Far too much is waiting. Nobody notices what is left out in a quiet moment. */
    private fun leaveOut(programme: Programme) {
        if (excessAt == 0L) excessAt = now()
        if (block.power > QUIET && now() - excessAt < 30_000) return
        Log.i("Welle", "Leaves out up to ${drift.excessUs / 1000} ms to be live again")
        // It may have become less in the meantime.
        val most = programme.tape.endUs - programme.placeUs - programme.reserveUs
        if (most > 0) unpacker.skip(min(drift.excessUs, most))
        drift.settle(now())
    }

    // What is heard

    private fun measure(programme: Programme) {
        val speaker = speaker ?: return
        val position = speaker.played
        if (position != played) {
            played = position
            movedAt = now()
            hasMoved = true
        }
        programme.heard(marks.timeAt(played, speaker.rate) ?: return, jump)
        if (isRunning && hasMoved && gain > 0) spectrum.hear(played - speaker.lag) else spectrum.stop()
    }

    private fun leftMs() = speaker?.let { (written - played) * 1000 / it.rate } ?: 0

    private fun isFull() = speaker?.let { isStuffed && !isRunning || written - played >= it.size - it.rate / 50 } ?: false

    /** The speaker gets nothing more, because nothing more came. */
    private fun isStarving() = used == sound.frames && unpacker.isAtEnd

    private fun isFading() = !hasMoved || isStarving() && leftMs() < FADE || finishedAt > 0 && finishedAt - now() < LAST_WORDS + FADE

    private fun hasStalled() = isRunning && leftMs() > 100 && now() - movedAt > STALLED

    private fun fill(programme: Programme) {
        val waitingUs = programme.tape.endUs - programme.placeUs
        if (waitingUs >= programme.reserveUs) return refill()
        tellSounding(programme, false)
        val percent = (max(waitingUs, 0) * 100 / programme.reserveUs).toInt().coerceIn(0, 99)
        if (percent == toldPercent || now() - toldPercentAt < 100 || toldUndecodable) return
        toldPercent = percent
        toldPercentAt = now()
        tell(programme) { it.filling(percent) }
    }

    private fun start() {
        val speaker = speaker ?: return
        state = State.SOUNDING
        isRunning = true
        hasMoved = false
        movedAt = now()
        speaker.play()
        if (isFresh) drift.start(now()) else drift.settle(now())
        isFresh = false
    }

    private fun goOn(programme: Programme) {
        if (!isRunning) return start()
        if (!hasMoved) return
        tellSounding(programme, true)
        // The last few frames may stay in the speaker until there are more.
        if (leftMs() <= 0 || leftMs() < 100 && now() - movedAt > 100) {
            if (isStarving()) return runDry(programme)
            // There is something to play, but the decoder has to be replaced.
            if (finishedAt == 0L) {
                silence()
                return refill()
            }
        }
        if (programme.isLive) {
            if (programme.changes != changes) {
                // Every source brings its sound in portions of its own.
                changes = programme.changes
                drift.start(now())
            } else if (!wasLive) {
                drift.settle(now())
            }
            drift.see(now(), programme.tape.endUs - programme.placeUs)
        } else if (wasLive) {
            drift.settle(now())
        }
        wasLive = programme.isLive
    }

    private fun runDry(programme: Programme) {
        silence()
        state = State.FILLING
        isFresh = true
        toldPercent = -1
        fill(programme)
    }

    /** The speaker shall start as soon as it is full. */
    private fun refill() {
        state = State.STARTING
        startingAt = now()
    }

    /** Moves the volume a little. False when it is where it should be. */
    private fun glide(volume: Float): Boolean {
        val time = now()
        val most = min(time - glidedAt, 10) / GLIDE.toFloat()
        glidedAt = time
        val speaker = speaker
        if (speaker == null || !isRunning || gain == volume) return false
        gain = if (gain < volume) min(volume, gain + most) else max(volume, gain - most)
        speaker.gain(gain)
        return gain != volume
    }

    private fun tellSounding(programme: Programme, on: Boolean) {
        if (on == toldSounding) return
        toldSounding = on
        tell(programme) { it.sounding(on) }
    }

    private fun tellPlace(programme: Programme) {
        val tape = programme.tape
        val placeUs = max(programme.placeUs, tape.oldestUs)
        val text = tape.textAt(placeUs)
        if (!hasTold || text != toldText) {
            toldText = text
            tell(programme) { it.text(text) }
        }
        val slide = tape.slideAt(placeUs)
        if (!hasTold || slide != toldSlide) {
            toldSlide = slide
            tell(programme) { it.slide(slide) }
        }
        val format = tape.formatAt(placeUs)
        if (format != null && format != toldFormat) {
            toldFormat = format
            tell(programme) { it.format(format) }
        }
        hasTold = true
    }

    companion object {
        const val FOREVER = Long.MAX_VALUE

        /** What the speaker holds in ms, enough for a device that is busy with something else for a moment. */
        private const val BUFFER = 400L

        /** How long the volume takes from one end to the other. */
        private const val GLIDE = 50L

        /** So long before the sound runs dry it begins to fade. */
        private const val FADE = 80L

        /** The most a step takes, unless it waits for the device. */
        private const val LONGEST = 100L

        /** How often to look after a paused programme. */
        private const val IDLE = 1000L
        private const val RETRY = 200L

        /** A speaker that does not move for so long will never move again. */
        private const val STALLED = 5000L

        /** So long a silence that is no fault of the station goes unmentioned. */
        private const val PATIENCE = 2000L
        private const val LAST_WORDS = 60L

        /** The mean square of -50 dB. */
        private const val QUIET = 1e-5f
    }
}
