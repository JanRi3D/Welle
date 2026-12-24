package me.ri3d.welle.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class LevelsTest {
    private val rate = 48000
    private val levels = Levels()
    private var time = 0L

    /** Seconds of sound, as [wave] makes it from the time in seconds, sent through in blocks. */
    private fun play(seconds: Double, size: Int = 1920, wave: (Double) -> Double): ShortArray {
        val out = ShortArray((seconds * rate).toInt() * 2)
        val block = Block()
        var at = 0
        while (at < out.size) {
            val frames = minOf(size, (out.size - at) / 2)
            block.reserve(frames)
            block.frames = frames
            block.rate = rate
            for (i in 0 until frames) {
                val sample = (wave(time++ / rate.toDouble()) * 32767).toInt().toShort()
                block.pcm[2 * i] = sample
                block.pcm[2 * i + 1] = sample
            }
            levels.process(block)
            block.pcm.copyInto(out, at, 0, frames * 2)
            at += frames * 2
        }
        return out
    }

    private fun sine(db: Double, hz: Double = 1000.0): (Double) -> Double = { 10.0.pow(db / 20) * sin(2 * PI * hz * it) }

    /** In dB of the peak of a sine. */
    private fun level(pcm: ShortArray, from: Int = 0, to: Int = pcm.size): Double {
        var sum = 0.0
        for (i in from until to) sum += (pcm[i] / 32767.0).pow(2)
        return 10 * log10(sum / (to - from) * 2)
    }

    private fun last(pcm: ShortArray, seconds: Double) = level(pcm, pcm.size - (seconds * rate).toInt() * 2)

    @Test
    fun `changes nothing while both are off`() {
        val random = Random(1)
        val noise = ShortArray(48000) { random.nextInt(65536).toShort() }
        var n = 0
        val out = play(0.5, size = 777) { noise[n++] / 32767.0 }
        // It only holds the sound back by two steps.
        for (i in 0 until 23_000) assertEquals((noise[i] / 32767.0 * 32767).toInt().toShort(), out[2 * (i + 128)])
    }

    @Test
    fun `what does not go on fades away`() {
        play(0.1) { 0.5 }
        levels.fade()
        val out = play(0.1) { 0.0 }
        val half = (0.5 * 32767).toInt()
        assertTrue("begins where it was", out[0] > half * 0.98)
        // Two steps of 64 frames on both sides.
        for (i in 2 until 256) assertTrue("$i", out[i - 2] - out[i] in 0..half / 100)
        for (i in 256 until out.size) assertEquals(0, out[i].toInt())
    }

    @Test
    fun `quiet and loud stations end up alike`() {
        levels.evenVolume = true
        for (db in listOf(-8.0, -12.0, -17.0, -22.0, -26.0)) {
            levels.restart()
            val out = play(25.0, wave = sine(db))
            assertEquals("$db", -17.0, last(out, 1.0), 0.5)
        }
        levels.restart()
        assertEquals("no more than 9 dB", -31.0, last(play(25.0, wave = sine(-40.0)), 1.0), 0.5)
        levels.restart()
        assertEquals("no more than 9 dB", -10.0, last(play(25.0, wave = sine(-1.0)), 1.0), 0.5)
    }

    @Test
    fun `other sample rates measure the same`() {
        levels.evenVolume = true
        val block = Block()
        for (rate in listOf(24000, 32000, 44100)) {
            levels.restart()
            var peak = 0
            repeat(25 * rate / 1000) { n ->
                block.frames = 1000
                block.rate = rate
                for (i in 0 until 1000) {
                    val sample = (3277 * sin(2 * PI * 1000 * (n * 1000 + i) / rate)).toInt().toShort()
                    block.pcm[2 * i] = sample
                    block.pcm[2 * i + 1] = sample
                }
                levels.process(block)
                peak = block.pcm.take(2000).maxOf { abs(it.toInt()) }
            }
            assertEquals("$rate", -17.0, 20 * log10(peak / 32767.0), 0.5)
        }
    }

    @Test
    fun `pauses do not raise the volume`() {
        levels.evenVolume = true
        levels.restart()
        // Two seconds of speech and one of near silence, for a minute.
        val speech = play(60.0) { t -> if (t % 3 < 2) sine(-23.0)(t) else sine(-60.0)(t) }
        val second = rate * 2
        val before = level(speech, 30 * second, 31 * second)
        val later = level(speech, 54 * second, 55 * second)
        assertEquals(-17.0, before, 0.7)
        assertEquals(before, later, 0.3)
        // Even if nothing comes for long.
        val silence = play(60.0, wave = sine(-70.0))
        assertEquals(-64.0, last(silence, 1.0), 0.7)
        assertEquals(-17.0, level(play(1.0, wave = sine(-23.0))), 0.7)
    }

    @Test
    fun `a programme that stays quiet is raised after a while`() {
        levels.evenVolume = true
        levels.restart()
        play(30.0, wave = sine(-10.0))
        val music = play(120.0, wave = sine(-25.0))
        assertEquals(-17.0, last(music, 1.0), 1.0)
    }

    @Test
    fun `a programme that gets loud is lowered soon`() {
        levels.evenVolume = true
        levels.restart()
        play(30.0, wave = sine(-26.0))
        val music = play(10.0, wave = sine(-8.0))
        assertEquals(-17.0, last(music, 0.5), 2.0)
    }

    @Test
    fun `the next station begins with a steady volume`() {
        levels.evenVolume = true
        levels.restart()
        // It ends while the volume is still on the way.
        play(1.0, wave = sine(-30.0))
        levels.restart()
        val next = play(0.4, wave = sine(-20.0))
        assertEquals(level(next, 4000, 8000), level(next, 24_000, 28_000), 0.2)
    }

    @Test
    fun `never clips`() {
        levels.evenVolume = true
        levels.restart()
        // Quiet for long, so that the gain is high, then sudden beats as loud as can be.
        play(20.0, wave = sine(-32.0))
        val beats = play(10.0) { t -> if (t % 0.5 < 0.05) sine(0.0, 60.0)(t % 0.5) else sine(-32.0)(t) }
        val peak = beats.maxOf { abs(it.toInt()) }
        assertTrue("$peak", peak <= 32767)
        // A sample that overflowed would show as a jump from one end to the other.
        val jump = (2 until beats.size).maxOf { abs(beats[it] - beats[it - 2]) }
        val input = 2 * PI * 60 / rate * 32767
        assertTrue("$jump", jump < 40 * input)
        for (i in 0 until beats.size step 2) assertTrue(abs(beats[i].toInt()) <= 32700)
    }

    @Test
    fun `only what came in too loud goes out too loud`() {
        val random = Random(5)
        val sent = ArrayList<Short>()
        val heard = ArrayList<Short>()
        val block = Block()
        var loud = 0
        // Half seconds from near silence to clipped, with the switches turned in between.
        repeat(60) { part ->
            if (part % 7 == 0) levels.evenVolume = random.nextInt(4) > 0
            if (part % 5 == 0) levels.lessNoise = random.nextBoolean()
            if (part % 20 == 19) levels.restart()
            sent.clear()
            heard.clear()
            val height = 10.0.pow(-random.nextInt(50) / 20.0) * 60_000
            repeat(18) {
                val frames = 1 + random.nextInt(2500)
                block.reserve(frames)
                block.frames = frames
                block.rate = rate
                for (i in 0 until 2 * frames) block.pcm[i] = (random.nextGaussian() * height / 3).toInt().coerceIn(-32768, 32767).toShort()
                for (i in 0 until 2 * frames) sent += block.pcm[i]
                levels.process(block)
                for (i in 0 until 2 * frames) heard += block.pcm[i]
            }
            // The first two steps are of the part before.
            for (i in 0 until heard.size - 256) {
                val before = sent[i].toInt()
                val after = heard[i + 256].toInt()
                if (abs(after) > 32700) loud++
                assertTrue("$before became $after", abs(after) <= maxOf(abs(before), 32700))
                assertTrue("$before became $after", before * after >= 0)
            }
        }
        assertTrue("some came in as loud as can be", loud > 0)
    }

    @Test
    fun `the gain moves without steps`() {
        val steady = sine(-20.0, 100.0)
        val slope = 2 * PI * 100 / rate * 3277
        fun check(pcm: ShortArray) {
            val jump = (2 until pcm.size).maxOf { abs(pcm[it] - pcm[it - 2]) }
            assertTrue("$jump", jump < slope * 3 + 2)
        }
        check(play(1.0, wave = steady).copyOfRange(1000, 90_000))
        levels.evenVolume = true
        levels.lessNoise = true
        check(play(5.0, wave = steady))
        levels.evenVolume = false
        levels.lessNoise = false
        check(play(3.0, wave = steady))
        assertEquals("back to where it was", -20.0, level(play(1.0, wave = steady)), 0.05)
    }

    @Test
    fun `hiss in pauses is faded down and speech stays as it is`() {
        levels.lessNoise = true
        levels.restart()
        val random = Random(3)
        val hiss = 10.0.pow(-58.0 / 20)
        val out = play(30.0) { t -> random.nextGaussian() * hiss + if (t % 4 < 2) sine(-18.0)(t) else 0.0 }
        val second = rate * 2
        val speech = level(out, 24 * second + 200, 26 * second)
        val pause = level(out, 27 * second + second / 2, 28 * second)
        val noise = 20 * log10(hiss * sqrt(2.0))
        assertEquals(-18.0, speech, 0.1)
        assertTrue("$noise became $pause", pause < noise - 7 && pause > noise - 13)
    }

    @Test
    fun `the first word after a pause is whole`() {
        levels.lessNoise = true
        levels.restart()
        play(10.0, wave = sine(-18.0))
        play(5.0, wave = sine(-65.0))
        val word = play(0.2, wave = sine(-18.0))
        assertTrue(level(word, 2 * 600, 2 * 1100) > -19.0)
    }

    @Test
    fun `quiet music is not touched by the noise filter`() {
        levels.lessNoise = true
        levels.restart()
        play(10.0, wave = sine(-20.0))
        val soft = play(10.0, wave = sine(-42.0))
        assertEquals(-42.0, last(soft, 1.0), 0.5)
    }
}
