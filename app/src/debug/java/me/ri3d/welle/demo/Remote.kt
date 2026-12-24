package me.ri3d.welle.demo

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import me.ri3d.welle.ui.Label

/**
 * Tells the computer what is on the screen, and where, so that a script can use Welle like a person:
 *
 *     adb shell am broadcast -a <package>.SCREEN --es find "Pause"    answers with the middle of that button
 *     adb shell am broadcast -a <package>.SCREEN --es hold "Preset 1" keeps a finger on it for a second
 *     adb shell am broadcast -a <package>.SCREEN                      answers with everything there is to read
 */
@SuppressLint("UnspecifiedRegisterReceiverFlag")
internal class Remote(app: Application) : BroadcastReceiver(), Application.ActivityLifecycleCallbacks {
    private var activity: Activity? = null

    init {
        app.registerActivityLifecycleCallbacks(this)
        val filter = IntentFilter(app.packageName + ".SCREEN")
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(this, filter, Context.RECEIVER_EXPORTED) else app.registerReceiver(this, filter)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val stage = activity?.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) as? ViewGroup
        if (stage == null) {
            if (isOrderedBroadcast) resultData = "not on the screen"
            return
        }
        // While a dialog is open nothing else can be reached.
        val dialog = (stage.getChildAt(1) as ViewGroup).getChildAt(0)?.takeIf { it.isClickable }
        val views = ArrayList<View>().also { collect(dialog ?: stage, it) }
        val held = intent.getStringExtra("hold")
        val name = intent.getStringExtra("find") ?: held
        val answer = if (name == null) views.mapNotNull(::reading).joinToString(" | ") else {
            val buttons = views.filter { it.isClickable && it !== dialog && it !is AbsListView }
            val button = buttons.find { it.words() == name } ?: buttons.find { it.words().startsWith(name) } ?: buttons.find { name in it.words() }
            if (held != null && button != null) hold(stage, button)
            button?.let { Rect().apply { it.getGlobalVisibleRect(this) } }?.run { "${centerX()},${centerY()}" } ?: "none"
        }
        if (isOrderedBroadcast) resultData = answer
    }

    /** The command line of Android 4.1 cannot hold a finger still. */
    private fun hold(stage: View, button: View) {
        val area = Rect().apply { button.getGlobalVisibleRect(this) }
        val start = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, area.exactCenterX(), area.exactCenterY(), 0)
            stage.rootView.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN)
        stage.postDelayed({ touch(MotionEvent.ACTION_UP) }, 900)
    }

    private fun collect(view: View, into: MutableList<View>) {
        if (view.visibility != View.VISIBLE || !view.getGlobalVisibleRect(Rect())) return
        into += view
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), into)
    }

    /** What this view alone says. */
    private fun reading(view: View): String? = when {
        view is Label -> view.text
        view !is ViewGroup || view.childCount == 0 -> view.contentDescription?.toString()
        else -> null
    }?.ifBlank { null }?.let { if (view.isSelected) "[$it]" else it }

    private fun View.words(): String = when {
        this is Label -> text
        !contentDescription.isNullOrEmpty() -> contentDescription.toString()
        this is ViewGroup -> (0 until childCount).map { getChildAt(it).words() }.filter { it.isNotEmpty() }.joinToString(" ")
        else -> ""
    }

    override fun onActivityResumed(activity: Activity) {
        this.activity = activity
    }

    override fun onActivityPaused(activity: Activity) {
        if (this.activity === activity) this.activity = null
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
