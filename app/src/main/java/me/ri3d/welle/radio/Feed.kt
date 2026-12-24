package me.ri3d.welle.radio

import me.ri3d.welle.data.Spot

/** Where the sound of a station comes from. It fills the player, and knows what to tell the listener until the sound is there. */
internal interface Feed {
    val status: Status

    /** How much of the reserve is there, for [Status.BUFFERING]. */
    val percent: Int

    /** The frequency in use, if the station has one. */
    val spot: Spot?

    /** What comes over the internet, "MP3 128 kbps", or empty. */
    val stream: String

    /** It loads, or will load, something over the internet. */
    val isWeb: Boolean

    /** Nothing is loaded at the moment, see [hold]. */
    val isHeld: Boolean

    fun open()

    /** The player paused; the memory fills up. */
    fun pause()

    /** The player goes on. */
    fun resume()

    /** The listener wants to hear it, although it plays: if something is wrong, it tries again at once. */
    fun again()

    /** The device has a network again: whatever waits for one tries now. */
    fun networkCame()

    /** Nobody needs more of it for now. Costs data otherwise, so that it only matters for the internet. */
    fun hold()

    fun close()

    // What the player tells

    fun sounding(on: Boolean)
    fun filling(percent: Int)
    fun undecodable()
}
