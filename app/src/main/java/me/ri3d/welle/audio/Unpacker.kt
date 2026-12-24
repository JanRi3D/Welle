package me.ri3d.welle.audio

import android.util.Log

/**
 * Unpacks a tape from any time on, whatever the decoders of the device do: they may throw at a broken frame,
 * swallow everything without a sound, or not know the format although they say so.
 */
internal class Unpacker(private val decoders: Decoders, private val now: () -> Long) {
    private var tape: Tape? = null
    private val reader = Tape.Reader()

    /** The reader has a frame that no decoder has taken yet. */
    private var isInHand = false

    private var format: Format? = null

    @Volatile
    private var lineup = Lineup(emptyList())

    @Volatile
    private var choice: Choice? = null
    private var decoder: Decoder? = null
    private var clock = DecoderClock()

    /** The sound is wanted from here on. What is unpacked before only warms the decoder up. */
    private var fromUs = 0L

    /** Up to here the sound has come out. */
    private var doneUs = 0L

    /** The frame that ends here was too much for a decoder. */
    private var brokenUs = 0L

    // The decoder in use.
    private var hasSounded = false
    private var silentUs = 0L
    private var swallowedUs = 0L
    private var heardAt = 0L
    private var askedAt = 0L

    /** How often a decoder failed since the last sound, and how often all of them did. */
    private var faults = 0
    private var rounds = 0
    private var notBefore = 0L

    /** This tape has given sound in this format. */
    private var hasPlayed = false

    /** The thread is with the decoder. */
    @Volatile
    private var isAway = false

    /** All frames were read, and nothing came out of the decoder. */
    var isAtEnd = false
        private set

    /** The sound that came last is the first in its format. */
    var hasTurned = false
        private set

    /** No decoder can play what is on the tape. */
    var isUndecodable = false
        private set

    /** The next sound shall be that of [timeUs]. */
    fun load(tape: Tape, timeUs: Long) {
        if (tape !== this.tape) {
            release()
            this.tape = tape
            format = null
            brokenUs = 0
            isUndecodable = false
        }
        isAtEnd = false
        aim(timeUs)
    }

    /** Leaves out some of what was not unpacked yet. */
    fun skip(lengthUs: Long) {
        val tape = tape ?: return
        tape.seek(reader, reader.timeUs + lengthUs)
        isInHand = tape.read(reader)
    }

    fun release() {
        stop()
        tape = null
        isInHand = false
    }

    private fun aim(timeUs: Long) {
        val tape = tape ?: return
        fromUs = timeUs
        doneUs = timeUs
        clock.forget()
        val sinceBroken = timeUs - brokenUs
        tape.seek(reader, timeUs, if (sinceBroken in 0..WARM_UP) sinceBroken else WARM_UP)
        isInHand = tape.read(reader)
    }

    private fun stop() {
        try {
            decoder?.release()
        } catch (e: RuntimeException) {
            Log.w("Welle", "Decoder ${choice?.name} does not let go: $e")
        }
        decoder = null
    }

    /** Fills in the next piece of sound. False if there is none yet, or at the end of the tape. */
    fun next(into: Block, patienceMs: Long): Boolean {
        val tape = tape ?: return false
        val time = now()
        // A decoder had no chance to be of use when nobody asked, or when it had nothing to do.
        if (time - askedAt > 500 || isAtEnd && swallowedUs <= ENOUGH / 2) heardAt = time
        askedAt = time
        isAtEnd = false
        if (!isInHand) isInHand = tape.read(reader)
        isAway = true
        try {
            if (isInHand && reader.format != format) {
                // First comes what the decoder still has of the old format.
                while (decoder?.take(into, LAST_WORDS) == true) if (isWanted(into)) return true
                turnTo(reader.format!!)
            }
            while (isUndecodable && isInHand && reader.format == format) isInHand = tape.read(reader)
            if (decoder == null && isInHand && reader.format == format) {
                if (time < notBefore || !start()) return false
            }
            feed(tape)
            while (decoder?.take(into, patienceMs) == true) {
                if (isWanted(into)) return true
                feed(tape)
            }
            isAtEnd = !isInHand
            if (isMute()) fail("gives no sound", isHopeless = !lineup.isPlayable)
        } catch (e: Exception) {
            fail(e.toString(), isHopeless = false)
        } finally {
            isAway = false
        }
        return false
    }

    /** The thread did not come back, says another one. If it is with a decoder, that one is not used again. */
    fun blame() {
        if (isAway) choice?.let(lineup::failed)
    }

    private fun turnTo(format: Format) {
        stop()
        lineup = decoders.lineup(format)
        if (lineup.best == null) lineup.forgive()
        this.format = format
        isUndecodable = false
        hasPlayed = false
        faults = 0
        rounds = 0
        notBefore = 0
    }

    private fun start(): Boolean {
        val best = lineup.best
        if (best == null) {
            lineup.forgive()
            // What has played before will play again as soon as the device is itself again.
            isUndecodable = !hasPlayed && (lineup.isEmpty || rounds > if (lineup.isPlayable) 2 else 0)
            notBefore = now() + if (rounds++ == 0) 1000 else 5000
            return false
        }
        choice = best
        clock = DecoderClock()
        hasSounded = false
        silentUs = 0
        swallowedUs = 0
        decoder = decoders.start(best, reader.format!!, reader.frame)
        heardAt = now()
        return true
    }

    private fun feed(tape: Tape) {
        val decoder = decoder ?: return
        while (isInHand && reader.format == format && swallowedUs < ENOUGH && decoder.put(reader.frame, reader.size, clock.next)) {
            val lengthUs = reader.format!!.frameUs
            clock.put(reader.timeUs, lengthUs)
            swallowedUs += lengthUs
            isInHand = tape.read(reader)
        }
    }

    /** Finds out where on the tape a sound belongs, and whether it is to be heard. */
    private fun isWanted(sound: Block): Boolean {
        if (sound.frames == 0) return false
        heardAt = now()
        swallowedUs = 0
        val lengthUs = sound.lengthUs
        if (!hasSounded) judge(sound)
        sound.timeUs = clock.take(sound.clockUs, lengthUs) ?: return false
        if (sound.timeUs + lengthUs <= fromUs) return false
        if (sound.timeUs < fromUs) sound.cut(((fromUs - sound.timeUs) * sound.rate / 1_000_000).toInt())
        if (sound.frames == 0) return false
        fromUs = Long.MIN_VALUE
        doneUs = sound.timeUs + sound.lengthUs
        faults = 0
        hasTurned = !hasPlayed
        hasPlayed = true
        return true
    }

    /** A decoder that cannot make sense of the frames may give silence instead. */
    private fun judge(sound: Block) {
        val choice = choice ?: return
        if (!sound.isEmpty) {
            hasSounded = true
            lineup.good(choice)
            return
        }
        silentUs += sound.lengthUs
        if (silentUs < 3_000_000 || lineup.isPlayable) return
        silentUs = 0
        lineup.silent(choice)
        if (lineup.best == choice) return
        Log.w("Welle", "Decoder $choice gives only silence")
        stop()
        aim(doneUs)
    }

    private fun isMute() = decoder != null && now() - heardAt > 2000 && (isInHand || swallowedUs > ENOUGH / 2)

    /** Goes on with another decoder where the sound broke off. */
    private fun fail(why: String, isHopeless: Boolean) {
        val choice = choice ?: return
        Log.w("Welle", "Decoder $choice failed: $why")
        val hadStarted = decoder != null
        stop()
        // It may have been a broken frame that is still to come out, so everything after the last sound is tried
        // once more. If that fails as well, it was the first of them.
        if (faults++ > 0 && hadStarted) {
            doneUs += format?.frameUs ?: 0
            brokenUs = doneUs
        }
        aim(doneUs)
        if (isHopeless || faults > if (lineup.isPlayable) 8 else 2) {
            lineup.failed(choice)
            faults = 0
        }
        notBefore = now() + if (faults > 2) faults * 50L else 0L
    }

    private companion object {
        /** Frames depend on those before them, more so in MP3 with a low bit rate. */
        const val WARM_UP = 300_000L

        /** A decoder that got so much sound and gave none back gets no more. */
        const val ENOUGH = 2_000_000L

        /** How long to wait for the last sound of an old format, in ms. */
        const val LAST_WORDS = 40L
    }
}
