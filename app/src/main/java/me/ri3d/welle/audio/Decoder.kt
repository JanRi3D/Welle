package me.ri3d.welle.audio

/** Unpacks the frames of one format. Any call may throw; the decoder is of no use after that. */
internal interface Decoder {
    /** Takes a frame, or returns false while it is busy. [clockUs] is told again with the sound. */
    fun put(frame: ByteArray, size: Int, clockUs: Long): Boolean

    /** Gives the next piece of sound, for which it waits a moment. False if there is none yet. */
    fun take(into: Block, patienceMs: Long): Boolean

    fun release()
}

/** The decoders of this device. */
internal interface Decoders {
    fun lineup(format: Format): Lineup

    /** Starts a decoder, or throws. [frame] is the first one it will get. */
    fun start(choice: Choice, format: Format, frame: ByteArray): Decoder
}

/** A decoder by its name, and how to talk to it. */
internal data class Choice(val name: String, val mime: String, val explicit: Boolean = true)

/**
 * The decoders that say they can play a format, the most promising first, and what came of trying them. Some take
 * everything and never return a sound, or return nothing but silence.
 */
internal class Lineup(private val choices: List<Choice>) {
    private val failed = HashSet<Choice>()
    private val silent = HashSet<Choice>()
    private var good: Choice? = null

    val isEmpty get() = choices.isEmpty()

    /** One of them has played this format before, so it can be played. */
    val isPlayable get() = synchronized(this) { good != null }

    /** The one to use. Null when none is left. */
    val best: Choice?
        get() = synchronized(this) {
            good?.takeIf { it !in failed }
                ?: choices.firstOrNull { it !in failed && it !in silent }
                ?: choices.firstOrNull { it !in failed }
        }

    fun good(choice: Choice) = synchronized(this) {
        good = choice
        silent.clear()
    }

    /** It gave only silence, but that may be all the station sends. */
    fun silent(choice: Choice) = synchronized(this) { silent.add(choice) }

    fun failed(choice: Choice) = synchronized(this) { failed.add(choice) }

    /** The fault may have been somewhere else, for example in a media server that had just died. */
    fun forgive() = synchronized(this) { failed.clear() }
}
