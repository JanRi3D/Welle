package me.ri3d.welle.system

/** What other apps leave of the sound. */
enum class Focus {
    FULL,

    /** Someone speaks for a moment, such as the navigation. The level comes back by itself. */
    BRIEFLY_QUIET,

    /** Someone needs the sound alone for a moment, such as a phone call. */
    BRIEFLY_SILENT,

    /** Another app plays for good. It does not come back by itself. */
    GONE,
}

/** Agrees with the other apps on who is heard. For the main thread. */
interface AudioFocus {
    /** What we have. [Focus.GONE] before the first [request]. */
    val focus: Focus
    var listener: ((Focus) -> Unit)?

    /** Another app is making music right now. */
    val othersPlay: Boolean

    /** Asks for the sound; false if it is refused, as during a phone call. */
    fun request(): Boolean
    fun release()
}
