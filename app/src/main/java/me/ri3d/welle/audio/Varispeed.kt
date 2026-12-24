package me.ri3d.welle.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Plays a little faster or slower: within each [CYCLE] frames the sound slides by the length of one of them.
 * That is 0.3 percent, which nobody hears, and it takes no more than a filter that shifts it by a fraction.
 */
internal class Varispeed {
    private var line = ShortArray(0)
    private var kept = 0

    /** How far the sound has slid, in parts of a cycle. */
    private var phase = 0
    private var going = 0

    init {
        clear()
    }

    /** The sound goes on elsewhere. */
    fun clear() {
        kept = CENTER
        if (line.size < 2 * kept) line = ShortArray(2 * kept)
        line.fill(0, 0, 2 * kept)
        phase = 0
        going = 0
    }

    /** [turn] is 1 to go faster, -1 to go slower and 0 for the true speed. It counts from the next cycle on. */
    fun run(from: Block, into: Block, turn: Int) {
        val have = kept + from.frames
        if (line.size < 2 * have) line = line.copyOf(2 * have)
        System.arraycopy(from.pcm, 0, line, 2 * kept, 2 * from.frames)
        into.reserve(from.frames + from.frames / CYCLE + 2)
        val filter = if (turn == 0 && phase == 0) NONE else filters
        var at = 0
        var out = 0
        while (at + TAPS <= have) {
            if (phase == 0) {
                going = turn
                if (going == 0) {
                    val rest = have - TAPS + 1 - at
                    System.arraycopy(line, 2 * (at + CENTER), into.pcm, 2 * out, 2 * rest)
                    out += rest
                    at += rest
                    break
                }
            }
            slide(filter, at, into.pcm, 2 * out)
            out++
            at++
            phase += going
            if (phase == CYCLE) {
                phase = 0
                at++
            } else if (phase < 0) {
                phase = CYCLE - 1
                at--
            }
        }
        kept = have - at
        System.arraycopy(line, 2 * at, line, 0, 2 * kept)
        into.frames = out
        into.rate = from.rate
        into.timeUs = from.timeUs
    }

    private fun slide(filter: FloatArray, at: Int, into: ShortArray, to: Int) {
        val line = line
        var f = phase * TAPS
        var i = 2 * at
        var left = 0f
        var right = 0f
        for (n in 0 until TAPS) {
            val weight = filter[f++]
            left += line[i++] * weight
            right += line[i++] * weight
        }
        into[to] = ((left + 32768.5f).toInt().coerceIn(0, 65535) - 32768).toShort()
        into[to + 1] = ((right + 32768.5f).toInt().coerceIn(0, 65535) - 32768).toShort()
    }

    private companion object {
        const val CYCLE = 334
        const val TAPS = 16
        const val CENTER = TAPS / 2 - 1
        val NONE = FloatArray(0)

        /** One filter for each part of a cycle: a windowed sinc. */
        val filters by lazy(LazyThreadSafetyMode.PUBLICATION) {
            FloatArray(CYCLE * TAPS).also { all ->
                for (phase in 0 until CYCLE) {
                    var sum = 0.0
                    val weights = DoubleArray(TAPS) { tap ->
                        val x = tap - CENTER - phase.toDouble() / CYCLE
                        val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
                        (sinc * (0.5 + 0.5 * cos(PI * x / (TAPS / 2)))).also { sum += it }
                    }
                    for (tap in 0 until TAPS) all[phase * TAPS + tap] = (weights[tap] / sum).toFloat()
                }
            }
        }
    }
}
