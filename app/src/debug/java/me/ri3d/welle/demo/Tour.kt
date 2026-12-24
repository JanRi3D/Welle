package me.ri3d.welle.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.ScrollView
import me.ri3d.welle.MainActivity
import me.ri3d.welle.data.Language
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap

/**
 * Walks through the boards in several sizes and both languages, and writes to the log what does not fit there: text that is
 * cut or gets very small, and things that lie on top of each other or outside of what they belong to.
 *
 *     adb shell am start -n me.ri3d.welle/.MainActivity --es tour "1280x720,800x480" --es only "Main,Day"
 */
internal class Tour(private val activity: Activity, boards: List<String>, sizes: List<String>) {
    private class Stop(val board: String, val language: Language, val size: String)

    private val stops = sizes.flatMap { size ->
        listOf(Language.ENGLISH, Language.GERMAN).flatMap { language -> boards.map { Stop(it, language, size) } }
    }
    private val clock = Handler(Looper.getMainLooper())

    fun go(at: Int = 0, tries: Int = 0) {
        val stop = stops.getOrNull(at) ?: return Log.i(TAG, "END after ${stops.size}").let {}
        val intent = Intent(activity, MainActivity::class.java).putExtra("board", stop.board).putExtra("language", stop.language.name)
        if (stop.size != "design") intent.putExtra("size", stop.size)
        activity.startActivity(intent)
        clock.postDelayed({
            // Another app has come to the front.
            if (!activity.hasWindowFocus() && tries < 40) return@postDelayed go(at, tries + 1)
            val stage = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
            for (fault in Inspector(stage).faults) Log.i(TAG, "${stop.board} | ${stop.language.name.take(2)} | ${stop.size} | $fault")
            go(at + 1)
        }, PAUSE_MS)
    }

    private companion object {
        const val TAG = "Tour"
        const val PAUSE_MS = 330L
    }
}

/** Looks at the dialog that is open, or else at the screen. */
private class Inspector(stage: ViewGroup) {
    private class Thing(val view: View, val name: String, val box: Rect, val isText: Boolean)

    private val things = ArrayList<Thing>()
    val faults = ArrayList<String>()

    init {
        val dialog = (stage.getChildAt(1) as ViewGroup).getChildAt(0)
        walk(dialog ?: stage.getChildAt(0), null, false)
        for ((i, a) in things.withIndex()) for (b in things.subList(i + 1, things.size)) {
            if (!a.isText && !b.isText && !(a.view is Tap && b.view is Tap)) continue
            if (a.view.isIn(b.view) || b.view.isIn(a.view)) continue
            val common = Rect(a.box)
            if (common.intersect(b.box) && common.width() > 2 && common.height() > 4) {
                faults += "OVERLAP ${common.width()}x${common.height()} at ${common.left},${common.top}: ${a.name} / ${b.name}"
            }
        }
    }

    private fun walk(view: View, plate: Board?, scrolls: Boolean) {
        val seen = Rect()
        if (view.visibility != View.VISIBLE || !view.getGlobalVisibleRect(seen)) return
        val box = view.box()
        when (view) {
            is Label -> label(view, plate, scrolls, seen)
            is Key -> key(view, box, scrolls, seen)
            is ViewGroup -> if (view is Tap) things += Thing(view, "tap '${view.words()}'", seen, false)
            else -> things += Thing(view, view.javaClass.simpleName.ifEmpty { "a picture" }, seen, false)
        }
        if (!scrolls && (seen.width() < box.width() - 1 || seen.height() < box.height() - 1)) {
            faults += "CLIPPED ${view.words().ifEmpty { view.javaClass.simpleName }}: only ${seen.width()}x${seen.height()} of ${box.width()}x${box.height()} show"
        }
        val parent = view.parent
        if (scrolls && parent is Board) {
            // What scrolls may lie outside of the screen, but not outside of its own board.
            val room = parent.box()
            if (box.bottom > room.bottom + 1 || box.right > room.right + 1) faults += "LOST ${view.words().ifEmpty { view.javaClass.simpleName }}: ends at ${box.right},${box.bottom}, its board at ${room.right},${room.bottom}"
        }
        if (view !is ViewGroup) return
        val inside = if (view is Board && (view.fill != 0 || view.border != 0) && view.parent is Board) view else plate
        for (i in 0 until view.childCount) walk(view.getChildAt(i), inside, scrolls || view is ScrollView || view is AbsListView)
    }

    private fun label(view: Label, plate: Board?, scrolls: Boolean, seen: Rect) {
        // Has the lines set, in case it was not drawn yet.
        if (view.text.isBlank() || view.linesFor(view.width / view.kit.k) == 0) return
        val setting = view.secret("setting")
        val size = setting.secret("size") as Float
        val lines = setting.secret("lines") as List<*>
        val paint = view.secret("paint") as Paint
        val k = view.kit.k
        paint.textSize = size * k
        val wide = lines.maxOf { paint.measureText(it as String) }
        val high = lines.size * view.line * size / view.size * k
        val name = "'${view.text.take(40)}'"
        if (lines.any { (it as String).endsWith("…") } && !view.text.endsWith("…")) faults += "CUT $name to '${lines.last()}' in ${(view.width / k).toInt()}"
        else if (size < view.size * .8f) faults += "SMALL $name ${view.size} -> $size"
        if (high > view.height + 3 * k) faults += "TALL $name: ${lines.size} lines need ${(high / k).toInt()}, there are ${(view.height / k).toInt()}"
        val all = view.box()
        val left = when (view.secret("align") as Align) {
            Align.START -> all.left.toFloat()
            Align.CENTER -> all.exactCenterX() - wide / 2
            Align.END -> all.right - wide
        }
        val top = when {
            view.secret("middle") as Boolean -> all.exactCenterY() - high / 2
            view.secret("bottom") as Boolean -> all.bottom - high
            else -> all.top.toFloat()
        }
        // The letters themselves, without the air above and below them.
        val air = high * .12f
        val text = Rect(left.toInt(), (top + air).toInt(), (left + wide).toInt(), (top + high - air).toInt())
        if (plate != null && !scrolls) {
            val p = plate.box()
            if (text.left < p.left + 3 || text.right > p.right - 3 || text.top < p.top || text.bottom > p.bottom) faults += "OUTSIDE $name of its plate: ${text.flattenToString()} in ${p.flattenToString()}"
        }
        if (text.intersect(seen)) things += Thing(view, name, text, true)
    }

    private fun key(view: Key, box: Rect, scrolls: Boolean, seen: Rect) {
        things += Thing(view, "key '${view.words()}'", seen, false)
        if (view.text.isEmpty()) return
        val paint = view.secret("paint") as Paint
        val k = view.kit.k
        paint.textSize = view.textSize * k
        val pad = if (view.start >= 0) view.start else 8f
        val beside = (if (view.stacked || view.icon == null) 0f else view.iconSize + view.gap) + if (view.tail == null) 0f else view.tailSize + view.gap
        val room = box.width() / k - 2 * minOf(pad, 16f) - beside
        val part = room / (paint.measureText(view.text) / k)
        if (part < .72f) faults += "CUT key '${view.text}' (%.2f)".format(part) else if (part < .9f) faults += "SMALL key '${view.text}' (%.2f)".format(part)
        if (!scrolls && box.height() / k < 44) faults += "FLAT key '${view.text}' is only ${(box.height() / k).toInt()} high"
    }

    private fun View.box(): Rect {
        val at = IntArray(2)
        getLocationInWindow(at)
        return Rect(at[0], at[1], at[0] + width, at[1] + height)
    }

    private fun View.isIn(other: View): Boolean {
        var parent = parent
        while (parent != null) {
            if (parent === other) return true
            parent = parent.parent
        }
        return false
    }

    private fun View.words(): String = when {
        this is Label -> text
        !contentDescription.isNullOrEmpty() -> contentDescription.toString()
        this is ViewGroup -> (0 until childCount).map { getChildAt(it).words() }.filter { it.isNotEmpty() }.joinToString(" ").take(40)
        else -> ""
    }

    private fun Any?.secret(name: String): Any? = this!!.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
}
