package me.ri3d.welle.system

import android.annotation.TargetApi
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import me.ri3d.welle.Welle
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.data.Overlay as Wish

/** Shows over other apps what the station says, for as long as the listener wants, and that there are traffic news. */
class Overlay(private val welle: Welle, private val loop: Loop) {
    private val context = welle.context
    private val prefs = welle.prefs
    private val texts = Texts(context, prefs)
    private val windows = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    /** While Welle is on the screen there are no pills. */
    var appVisible = false
        set(value) {
            if (field == value) return
            field = value
            look()
        }

    private var pill: Pill? = null

    /** The station whose traffic news are on the pill. */
    private var news: Station? = null
    private val seen = Seen()
    private var stop: () -> Unit = {}

    init {
        welle.radio.changes += { look() }
        prefs.changes += { name -> if (name == Prefs::overlay.name || name == Prefs::language.name) startOver() }
        context.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(new: Configuration) = startOver()

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
    }

    private fun startOver() {
        hide()
        look()
    }

    private fun look() {
        val state = welle.radio.state
        val isNew = seen.look(state)
        val traffic = state.traffic
        when {
            appVisible -> hide()
            traffic != null -> if (news != traffic) showNews(traffic)
            !state.on || prefs.overlay == Wish.OFF -> hide()
            news != null || prefs.overlay == Wish.ALWAYS || isNew -> showText(state, isNew)
            pill != null -> showText(state, isNew = false)
        }
    }

    private fun showNews(station: Station) {
        hide()
        if (!isAllowed()) return
        val kit = kit()
        show(NewsPill(kit, station, most(kit)) { welle.radio.skipTraffic() }, LayoutParams.FLAG_NOT_TOUCH_MODAL)
        news = station
    }

    /** Whatever the station says can be read for a while. A pill that is there only learns how it goes on. */
    private fun showText(state: RadioState, isNew: Boolean) {
        val station = state.station ?: return
        if (news != null) hide()
        if (pill == null && !isAllowed()) return
        if (prefs.overlay != Wish.ALWAYS) {
            if (isNew) {
                stop()
                stop = loop.later(prefs.overlay.seconds * 1000L, ::hide)
            } else if (pill == null) return
        }
        val pill = pill as? TextPill ?: TextPill(kit())
        val line = state.words()?.read(texts.get()) ?: state.text?.text.orEmpty()
        if (pill.show(station, line, most(pill.kit))) show(pill, LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    private fun isAllowed() = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

    private fun kit(): Kit {
        val screen = context.resources.displayMetrics
        return Kit(context, minOf(screen.widthPixels, screen.heightPixels) / 720f, texts.get(), welle.logos)
    }

    /** The most units a pill may be wide. */
    private fun most(kit: Kit) = context.resources.displayMetrics.widthPixels / kit.k - 2 * MARGIN

    // Windows

    private fun show(pill: Pill, touch: Int) {
        val place = place(pill, touch)
        try {
            if (pill === this.pill) return windows.updateViewLayout(pill, place)
            windows.addView(pill, place)
            this.pill = pill
        } catch (e: RuntimeException) {
            Log.w("Welle", "Nothing can be shown over other apps: $e")
        }
    }

    @Suppress("DEPRECATION")
    private fun place(pill: Pill, touch: Int): LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= 26) LayoutParams.TYPE_APPLICATION_OVERLAY else LayoutParams.TYPE_SYSTEM_ALERT
        val flags = LayoutParams.FLAG_NOT_FOCUSABLE or touch
        return LayoutParams(Math.round(pill.kit.px(pill.wide)), Math.round(pill.kit.px(pill.high)), type, flags, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = Math.round(pill.kit.px(MARGIN))
            windowAnimations = android.R.style.Animation_Toast
            title = "Welle"
            if (Build.VERSION.SDK_INT >= 31 && touch == LayoutParams.FLAG_NOT_TOUCHABLE) alpha = letsTouchesPass()
        }
    }

    /** Android keeps touches from the app below if it can hardly be seen through the pill. */
    @TargetApi(31)
    private fun letsTouchesPass() = (context.getSystemService(Context.INPUT_SERVICE) as InputManager).maximumObscuringOpacityForTouch

    private fun hide() {
        stop()
        stop = {}
        news = null
        val old = pill ?: return
        pill = null
        try {
            windows.removeView(old)
        } catch (e: RuntimeException) {
            Log.w("Welle", "A pill was gone already: $e")
        }
    }

    /** Remembers what the station has said, to notice when it says something else. */
    private class Seen {
        private var station: String? = null
        private var text: String? = null

        /** Tells whether there is something new to read: another text or station, or the radio was off before. */
        fun look(state: RadioState): Boolean {
            // Text goes away for a moment during traffic news and when the station is tuned again.
            val now = state.text?.text?.ifEmpty { null } ?: text.takeIf { station == state.station?.id }
            val isNew = state.on && (state.station?.id != station || now != text)
            station = state.station?.id.takeIf { state.on }
            text = now
            return isNew
        }
    }

    private companion object {
        /** Units between a pill and the edges of the screen. */
        const val MARGIN = 20f
    }
}
