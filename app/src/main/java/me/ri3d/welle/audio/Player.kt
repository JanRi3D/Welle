package me.ri3d.welle.audio

/**
 * Plays one programme and keeps its last minutes in memory, packed as they came. Sound, texts and
 * pictures share one time line, so that after a pause everything goes on together.
 *
 * All calls come from the main thread, and [Listener] is called there.
 */
interface Player {
    /**
     * Starts a new programme. What played before falls silent at once, and what its source still
     * sends is ignored.
     *
     * [keepSeconds] of it can be gone back to; 0 keeps only what is needed to play. [reserveMs] is
     * collected before the first sound and again after the sound ran dry: little for the antenna,
     * more for the internet.
     */
    fun open(keepSeconds: Int, reserveMs: Int): Sink

    /**
     * The programme that is open goes on from another source. Its memory and the listener's place stay; what the old
     * source still sends is ignored.
     */
    fun goOn(reserveMs: Int): Sink

    /** From now on so many seconds of the programme that is open can be gone back to. What is gone already does not return. */
    fun keep(seconds: Int)

    /** Silence, and the memory is given back. */
    fun close()

    /**
     * Plays something else for a while, such as traffic news, always live and never paused. The
     * programme before is set aside with its memory and its place; its sink ignores what comes.
     */
    fun interlude(reserveMs: Int): Sink

    /** Ends the interlude. The programme set aside goes on where it was, or live if it was live, and its sink takes frames again. */
    fun endInterlude()

    /** Stops the sound; the source goes on filling the memory. */
    fun pause()

    /** Goes on where [pause] stopped, or at the oldest second that is left. */
    fun play()

    /** Goes back in time, as far as there is something. Works while paused, too. */
    fun back(seconds: Int)

    /** Jumps to the newest sound. */
    fun live()

    /** Seconds between what is heard and what is sent right now. 0 when the radio is live. */
    val behind: Int

    /** Seconds before live that are in memory, never less than [behind]. */
    val kept: Int

    /** Paused, and the memory holds all it may. More only pushes the oldest out; a web stream can stop loading. */
    val isFull: Boolean

    /** 0 to 1. Changes glide, so they never click. */
    var volume: Float

    /** Makes all stations equally loud. */
    var evenVolume: Boolean

    /** Fades down hiss in quiet passages. */
    var lessNoise: Boolean

    /** 24 bars from low to high, each 0 to 1, of what is heard now. False while it is silent. */
    fun spectrum(into: FloatArray): Boolean

    var listener: Listener?

    interface Listener {
        /** The sound started, or it ran dry because nothing more came. Not called for [pause] and [play]. */
        fun sounding(on: Boolean)

        /** How much of the reserve is there, 0 to 99, while waiting for the sound to start. */
        fun filling(percent: Int)

        /** The text and picture that belong to what is heard now. Null when there is none (yet). */
        fun text(text: RadioText?)
        fun slide(slide: Slide?)

        /** The format of what is heard. */
        fun format(format: Format)

        /** No decoder on this device can play this programme. */
        fun undecodable()
    }
}
