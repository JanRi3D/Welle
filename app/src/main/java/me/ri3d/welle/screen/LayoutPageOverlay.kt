package me.ri3d.welle.screen

import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Overlay
import me.ri3d.welle.data.Prefs

/**
 * The wish to show the text of the station over other apps. From Android 6 on the listener has to allow that first,
 * on a page of the system that Welle can only open.
 */
internal class LayoutPageOverlay(
    private val prefs: Prefs,
    private val loop: Loop,
    private val isAllowed: () -> Boolean,
    /** Opens the page of the system. False if there is none. */
    private val ask: () -> Boolean,
    /** It is off again, because it was not allowed on that page, or because there is no such page. */
    private val refused: (hadPage: Boolean) -> Unit,
) {
    private var checking: (() -> Unit)? = null

    private val isMissing get() = prefs.overlay != Overlay.OFF && !isAllowed()

    fun choose(overlay: Overlay) {
        prefs.overlay = overlay
        if (isMissing && !ask()) refuse(hadPage = false)
    }

    /** For when the listener may have been on that page of the system. */
    fun check() {
        if (!isMissing) return
        // Android 8.0 needs a moment until it knows what was allowed.
        checking = loop.later(PATIENCE_MS) { if (isMissing) refuse(hadPage = true) }
    }

    fun stop() {
        checking?.invoke()
        checking = null
    }

    private fun refuse(hadPage: Boolean) {
        prefs.overlay = Overlay.OFF
        refused(hadPage)
    }

    private companion object {
        const val PATIENCE_MS = 600L
    }
}
