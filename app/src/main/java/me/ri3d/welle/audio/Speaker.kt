package me.ri3d.welle.audio

/** Takes sound of one rate, 16 bit and two channels, and plays it after a while. Any call may throw. */
internal interface Speaker {
    val rate: Int

    /** How many frames fit in. */
    val size: Int

    /** How many frames it has played by now. */
    val played: Long

    /** How many frames later than [played] says they come to the ear. */
    val lag: Int

    /** 0 to 1, at once, also for what was already written. */
    fun gain(gain: Float)

    fun play()

    /** What was written stays for the next [play]. */
    fun pause()

    /** Plays what was written, and then no more. */
    fun finish()

    /** Returns how many frames it took. It takes at least what there is room for. */
    fun write(pcm: ShortArray, from: Int, frames: Int): Int

    fun release()
}
