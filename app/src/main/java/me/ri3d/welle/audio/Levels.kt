package me.ri3d.welle.audio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Makes all stations equally loud and fades down hiss, with one gain that moves in a straight line over
 * each step of [STEP] frames. The sound waits for two steps, so the gain is down before a peak gets there.
 */
internal class Levels {
    /** Moves the loudness slowly to [TARGET]. */
    @Volatile
    var evenVolume = false

    /** Makes quiet passages quieter still. */
    @Volatile
    var lessNoise = false

    private val loudness = Loudness()
    private var weighting = Weighting(48000)
    private var rate = 48000

    private val held = ShortArray(2 * 2 * STEP)
    private var at = 0

    private var gain = 1f
    private var slope = 0f
    private var goal = 1f

    /** The loudest sample of the step that comes in and of the one before. */
    private var peak = 0
    private var peakBefore = 0

    private var evenDb = 0f
    private var evenGain = 1f
    private var wasEven = false
    private var hurry = 0
    private var hush = 1f
    private var envelope = 0f
    private var limit = 1f

    private var power = 0f
    private var tenth = 0f
    private var steps = 0

    // What the filters remember.
    private var shelf1 = 0f
    private var shelf2 = 0f
    private var high1 = 0f
    private var high2 = 0f
    private var low1 = 0f
    private var low2 = 0f

    /** Another programme begins. The gain stays until it is known how loud that one is, for most are alike. */
    fun restart() {
        loudness.restart()
        hurry = HURRY
        clear()
    }

    /** The sound goes on elsewhere; what waits here is not wanted any more. */
    fun clear() {
        held.fill(0)
        at = 0
        peakBefore = 0
        peak = 0
        power = 0f
        gain = goal
        slope = 0f
        shelf1 = 0f
        shelf2 = 0f
        high1 = 0f
        high2 = 0f
        low1 = 0f
        low2 = 0f
    }

    /** What comes next does not go on from what waits here, so that fades away. */
    fun fade() {
        val size = held.size
        for (i in 0 until size) {
            val h = (2 * at + i) % size
            held[h] = (held[h] * (size - i) / size).toShort()
        }
    }

    fun process(block: Block) {
        if (block.rate != rate) {
            rate = block.rate
            weighting = Weighting(rate)
            clear()
        }
        var from = 0
        while (from < block.frames) {
            val run = min(block.frames - from, STEP - at % STEP)
            if (isIdle) pass(block.pcm, 2 * from, run) else work(block.pcm, 2 * from, run)
            from += run
            at += run
            if (at % STEP == 0) turn()
            if (at == 2 * STEP) at = 0
        }
    }

    private val isIdle get() = !evenVolume && !lessNoise && goal == 1f && gain == 1f && evenDb == 0f && hush == 1f && limit == 1f

    /** Only holds the sound back. */
    private fun pass(pcm: ShortArray, from: Int, frames: Int) {
        val held = held
        var h = 2 * at
        for (i in from until from + 2 * frames) {
            val sample = pcm[i]
            pcm[i] = held[h]
            held[h++] = sample
        }
        // Not looked at, so it may be as loud as can be.
        peak = FULL
    }

    private fun work(pcm: ShortArray, from: Int, frames: Int) {
        val held = held
        val b0 = weighting.b0
        val b1 = weighting.b1
        val b2 = weighting.b2
        val a1 = weighting.a1
        val a2 = weighting.a2
        val pole = weighting.pole
        val slope = slope
        var gain = gain
        var peak = peak
        var power = power
        var s1 = shelf1
        var s2 = shelf2
        var x1 = high1
        var y1 = high2
        var u1 = low1
        var v1 = low2
        var h = 2 * at
        var i = from
        val end = from + 2 * frames
        while (i < end) {
            val left = pcm[i].toInt()
            val right = pcm[i + 1].toInt()
            pcm[i] = ((held[h] * gain + 32768.5f).toInt() - 32768).toShort()
            pcm[i + 1] = ((held[h + 1] * gain + 32768.5f).toInt() - 32768).toShort()
            held[h] = left.toShort()
            held[h + 1] = right.toShort()
            gain += slope
            if (left > peak) peak = left else if (-left > peak) peak = -left
            if (right > peak) peak = right else if (-right > peak) peak = -right
            // Only the middle goes through the filters. The sides have little that these would change.
            val middle = (left + right) * 0.5f
            val side = (left - right) * 0.5f
            val s = middle - a1 * s1 - a2 * s2
            val x = b0 * s + b1 * s1 + b2 * s2
            s2 = s1
            s1 = s
            val y = x - x1 + pole * y1
            x1 = x
            y1 = y
            val v = y - u1 + pole * v1
            u1 = y
            v1 = v
            power += v * v + side * side
            h += 2
            i += 2
        }
        this.gain = gain
        this.peak = peak
        this.power = power
        shelf1 = s1
        shelf2 = s2
        high1 = x1
        high2 = y1
        low1 = u1
        low2 = v1
    }

    /** At the end of a step: decides which gain the next one ends with. */
    private fun turn() {
        if (isIdle) {
            peakBefore = FULL
            peak = 0
            slope = 0f
            return
        }
        val now = power * (2f / STEP / (FULL.toFloat() * FULL))
        power = 0f
        if (now < 1e-14f) {
            // Numbers that are almost zero would take the processor very long.
            high2 = 0f
            low2 = 0f
        }
        tenth += now
        if (++steps >= rate / 10 / STEP) {
            measure(tenth / steps)
            tenth = 0f
            steps = 0
        }
        follow(now)

        // The step that goes out next came in before the last one. Its gain has to suit both.
        val loudest = max(peak, peakBefore)
        peakBefore = peak
        peak = 0
        val wanted = evenGain * hush
        limit = min(1f, limit * RECOVERY)
        if (wanted > 1f && wanted * limit * loudest > CEILING) limit = CEILING / (wanted * loudest)
        gain = goal
        goal = wanted * limit
        slope = (goal - gain) / STEP
    }

    /** Ten times a second. */
    private fun measure(power: Float) {
        if (evenVolume || lessNoise) loudness.add(power)
        if (evenVolume != wasEven) {
            wasEven = evenVolume
            hurry = HURRY
        }
        val wanted = when {
            !evenVolume -> 0f
            loudness.counted < 3 -> evenDb
            else -> (TARGET - loudness.level).coerceIn(-RANGE, RANGE)
        }
        val most = if (hurry > 0) FAST else if (wanted < evenDb) DOWN else UP
        if (hurry > 0 && wanted != evenDb) hurry--
        evenDb = if (abs(wanted - evenDb) <= most) wanted else if (wanted > evenDb) evenDb + most else evenDb - most
        evenGain = if (evenDb == 0f) 1f else 10f.pow(evenDb / 20)
    }

    /** Below a threshold every decibel less becomes three, down to [QUIETEST]. Words open the gain at once, pauses close it slowly. */
    private fun follow(power: Float) {
        envelope = max(power, envelope * 0.985f)
        var wanted = 1f
        if (lessNoise) {
            val level = if (loudness.counted < 3) TARGET else loudness.level
            val threshold = Loudness.toPower((level - BELOW).coerceIn(-60f, -40f))
            wanted = (envelope / threshold).coerceIn(QUIETEST, 1f)
        }
        hush += (wanted - hush) * (if (wanted > hush) 0.2f else 0.004f)
        if (abs(wanted - hush) < 0.001f) hush = wanted
    }

    private companion object {
        const val STEP = 64
        const val FULL = 32768

        /** Leaves a hair's breadth for rounding. */
        const val CEILING = 32700f

        /** How fast the limiter lets go, for each step. That is 6 dB in 150 ms. */
        const val RECOVERY = 1.006f

        /** The common loudness in LUFS, in the middle between quiet and loud stations. */
        const val TARGET = -17f

        /** The most that is changed, in dB. */
        const val RANGE = 9f

        /** Decibels for each tenth of a second: at first, and later. What is too loud is worse than what is too quiet. */
        const val FAST = 0.6f
        const val DOWN = 0.2f
        const val UP = 0.05f

        /** How many tenths of a second a new programme is adapted to in a hurry. */
        const val HURRY = 30

        /** Hiss is this far below the programme. */
        const val BELOW = 26f
        const val QUIETEST = 0.25f
    }
}
