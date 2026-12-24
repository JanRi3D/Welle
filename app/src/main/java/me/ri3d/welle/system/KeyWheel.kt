package me.ri3d.welle.system

import android.content.Context
import android.content.res.Resources
import android.view.KeyEvent
import me.ri3d.welle.R
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.ui.Kit

/**
 * The buttons as the listener assigned them, wherever their presses come from: the activity asks [jobOf]
 * about its keys, media buttons arrive at [mediaButton], and the broadcasts of head units are heard while
 * [hears] is set. A press that comes on two of these ways counts once.
 */
class KeyWheel(context: Context, private val prefs: Prefs, loop: Loop) : Wheel {
    override val changes = Changes<Wheel>()
    override var learner: ((key: Int) -> Unit)? = null

    /** Does the job of a press that no activity sees. False if it is not meant for Welle. */
    internal var work: (job: Job, key: Int, way: Way) -> Boolean = { _, _, _ -> false }

    private val commands = CarCommands(context, ::take)

    /** The broadcasts of head units count as presses. */
    var hears by commands::listening

    private val echoes = Echoes(loop)
    private var assignment = read()

    /** When the last key went down. That tells whether the same press comes again. */
    private var lastDown = 0L

    /** Welle had a use for the last press. Whoever gets a press has to get its release, too. */
    private var isUsed = false

    init {
        prefs.changes += { name ->
            if (name == Prefs::wheel.name || name == Prefs::wheelSwapped.name) {
                assignment = read()
                changes.tell(this)
            }
        }
    }

    private fun read() = Assignment.read(prefs.wheel, prefs.wheelSwapped)

    override fun keyFor(job: Job): Int? = assignment.keyFor(job)

    override fun assign(job: Job, key: Int?) {
        if (key == null || isButton(key)) prefs.wheel = assignment.with(job, key).toString()
    }

    override fun swap() {
        prefs.wheelSwapped = !prefs.wheelSwapped
    }

    /** Null also when the learner took the press, or when it was here before on another way. */
    override fun jobOf(event: KeyEvent): Job? {
        if (!event.isPress) return if (learner == null) assignment.jobOf(event.keyCode) else null
        lastDown = event.downTime
        return press(event.keyCode, Way.KEY)
    }

    /** A media button. True if Welle had a use for it, so that nobody else has to look at it. */
    internal fun mediaButton(event: KeyEvent, way: Way): Boolean {
        if (learner == null && assignment.jobOf(event.keyCode) == null) return false
        // What the activity does not use, Android sends once more as a media button, sometimes much later.
        if (event.isPress && (event.downTime == 0L || event.downTime != lastDown)) {
            lastDown = event.downTime
            take(event.keyCode, way)
        }
        return isUsed
    }

    /** The job to do for a press, or null if there is none, if the learner took it, or if it was here before. */
    internal fun press(key: Int, way: Way): Job? {
        val learner = learner
        val job = assignment.jobOf(key)
        if (!isButton(key) || (job == null && learner == null)) return null
        if (echoes.isEcho(key, job, way)) return null
        isUsed = true
        if (learner == null) return job
        learner(key)
        return null
    }

    private fun take(key: Int, way: Way) {
        press(key, way)?.let { isUsed = work(it, key, way) }
    }

    /** The finger came down; neither held nor released. */
    private val KeyEvent.isPress get() = action == KeyEvent.ACTION_DOWN && repeatCount == 0

    companion object {
        /** False for keys that keep their meaning: those of the system, the volume, and what a rotary knob sends. */
        fun isButton(key: Int): Boolean = key !in KEPT

        /** What the settings call a button. */
        fun name(key: Int, context: Context): String = name(key, context.resources)

        /** The same in the language of a screen. */
        fun name(key: Int, kit: Kit): String = NAMES[key]?.let { kit.text(it) } ?: kit.text(R.string.system_key_other, key)

        fun name(key: Int, texts: Resources): String =
            NAMES[key]?.let(texts::getString) ?: texts.getString(R.string.system_key_other, key)

        private val KEPT = setOf(
            KeyEvent.KEYCODE_UNKNOWN,
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_DPAD_UP_LEFT,
            KeyEvent.KEYCODE_DPAD_UP_RIGHT,
            KeyEvent.KEYCODE_DPAD_DOWN_LEFT,
            KeyEvent.KEYCODE_DPAD_DOWN_RIGHT,
            KeyEvent.KEYCODE_NAVIGATE_PREVIOUS,
            KeyEvent.KEYCODE_NAVIGATE_NEXT,
            KeyEvent.KEYCODE_NAVIGATE_IN,
            KeyEvent.KEYCODE_NAVIGATE_OUT,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_ESCAPE,
        )

        private val NAMES = mapOf(
            KeyEvent.KEYCODE_MEDIA_NEXT to R.string.system_key_next,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS to R.string.system_key_previous,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to R.string.system_key_play_pause,
            KeyEvent.KEYCODE_MEDIA_PLAY to R.string.system_key_play,
            KeyEvent.KEYCODE_MEDIA_PAUSE to R.string.system_key_pause,
            KeyEvent.KEYCODE_MEDIA_STOP to R.string.system_key_stop,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to R.string.system_key_forward,
            KeyEvent.KEYCODE_MEDIA_REWIND to R.string.system_key_rewind,
            KeyEvent.KEYCODE_HEADSETHOOK to R.string.system_key_headset,
            KeyEvent.KEYCODE_VOLUME_UP to R.string.system_key_volume_up,
            KeyEvent.KEYCODE_VOLUME_DOWN to R.string.system_key_volume_down,
            KeyEvent.KEYCODE_VOLUME_MUTE to R.string.system_key_mute,
            KeyEvent.KEYCODE_MUTE to R.string.system_key_mute,
            KeyEvent.KEYCODE_CALL to R.string.system_key_call,
            KeyEvent.KEYCODE_ENDCALL to R.string.system_key_hang_up,
            KeyEvent.KEYCODE_VOICE_ASSIST to R.string.system_key_voice,
            KeyEvent.KEYCODE_ASSIST to R.string.system_key_voice,
            KeyEvent.KEYCODE_MENU to R.string.system_key_menu,
            KeyEvent.KEYCODE_SEARCH to R.string.system_key_search,
            KeyEvent.KEYCODE_CHANNEL_UP to R.string.system_key_channel_up,
            KeyEvent.KEYCODE_CHANNEL_DOWN to R.string.system_key_channel_down,
        )
    }
}
