package me.ri3d.welle.screen

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Ring
import me.ri3d.welle.ui.Segments
import me.ri3d.welle.ui.Stepper
import me.ri3d.welle.ui.Switch
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight
import kotlin.math.floor
import kotlin.reflect.KMutableProperty0

private val P = Palette.SETTINGS

/**
 * The columns of a page of the settings, side by side, as wide as their weights say. If one of them
 * would get narrower than it can be, they go into fewer columns, one under the other. The page then
 * scrolls.
 */
class Columns(kit: Kit, private val columns: List<Column>, private val gap: Float) : Board(kit) {
    init {
        columns.forEach(::add)
    }

    /** The height that all columns need on a page of this width. */
    fun high(width: Float) = if (fits(width)) columns.maxOf { high(it, wide(it, width)) } else stack(width).maxOf { it.y + it.h }

    /** The edges of a column lie on whole pixels, which can make it a little narrower than [width], and a text in it a line longer. */
    private fun high(column: Column, width: Float) = column.high(floor(width * kit.k + .01f) / kit.k)

    override fun arrange(w: Float, h: Float) {
        if (!fits(w)) return stack(w).forEachIndexed { i, area -> columns[i].at(area.x, area.y, area.w, area.h) }
        var x = 0f
        for (column in columns) {
            column.at(x, 0f, wide(column, w), h)
            x += wide(column, w) + gap
        }
    }

    private fun wide(column: Column, page: Float) = (page - gap * (columns.size - 1)) * column.weight / columns.sumOf { it.weight.toDouble() }.toFloat()

    private fun fits(page: Float) = columns.all { wide(it, page) >= it.least }

    /** Each column goes where the page ends first. One that needs more than that goes under all others and takes the whole width. */
    private fun stack(page: Float): List<Area> {
        val count = maxOf(1, ((page + gap) / (Column.LEAST + gap)).toInt())
        val each = (page - gap * (count - 1)) / count
        val ends = FloatArray(count)
        return columns.map { column ->
            if (column.least > each) {
                Area(0f, ends.max(), page, high(column, page)).also { ends.fill(it.y + it.h + SPACE) }
            } else {
                val i = ends.indices.minBy { ends[it] }
                Area(i * (each + gap), ends[i], each, high(column, each)).also { ends[i] += it.h + SPACE }
            }
        }
    }

    private companion object {
        const val SPACE = 24f
    }
}

/**
 * Parts of a page, one above the other. The rows share the height that is left over, up to a limit;
 * everything else is as high as it says. What is gone takes no room.
 *
 * [least] is the width that the column needs at least.
 */
class Column(kit: Kit, val weight: Float = 1f, val least: Float = LEAST) : Board(kit) {
    /** [most] is 0 for parts that do not grow. */
    private class Part(val view: View, val above: Float, val most: Float, val high: (Float) -> Float)

    private val all = ArrayList<Part>()
    private val parts get() = all.filter { it.view.visibility != GONE }

    /** The height that the column needs if it is [width] wide. */
    fun high(width: Float) = parts.sumOf { (it.above + it.high(width)).toDouble() }.toFloat()

    override fun arrange(w: Float, h: Float) {
        val parts = parts
        val highs = parts.map { it.high(w) }.toFloatArray()
        var free = h - parts.sumOf { it.above.toDouble() }.toFloat()
        val rows = ArrayList<Int>()
        for ((i, part) in parts.withIndex()) if (part.most > 0) rows += i else free -= highs[i]
        // Rows that need more than their share get it, the others share the rest.
        do {
            val large = rows.filter { highs[it] > free / rows.size }
            for (i in large) free -= highs[i]
            rows.removeAll(large)
        } while (large.isNotEmpty())
        for (i in rows) highs[i] = minOf(free / rows.size, maxOf(highs[i], parts[i].most))
        var y = 0f
        for ((i, part) in parts.withIndex()) {
            y += part.above
            part.view.at(0f, y, w, highs[i])
            y += highs[i]
        }
    }

    /** Adds a part. [high] tells its height for a width; if [most] is more than that, it may grow up to there. */
    fun <V : View> part(view: V, above: Float = 0f, most: Float = 0f, high: (width: Float) -> Float): V {
        all += Part(view, above, most, high)
        rearrange()
        return add(view)
    }

    /** The small title of a column, or of a group in it. */
    fun heading(text: String, above: Float = 0f): Label {
        val label = Label(kit, 20f, Weight.SEMIBOLD, 26f, P.muted)
        label.text = text
        val board = part(Board(kit), above) { 46f }
        board.add(label)
        board.arranged { w, _ -> label.at(0f, 12f, w, 26f) }
        return label
    }

    /** A paragraph of small text. */
    fun prose(text: String, above: Float = 16f, size: Float = 21f, line: Float = 28f, color: Int = P.muted): Label {
        val label = Label(kit, size, Weight.REGULAR, line, color, maxLines = 20)
        label.text = text
        return part(label, above) { label.tall(it) }
    }

    fun row(row: Row, most: Float = MOST) = part(row, most = most, high = row::high)

    /** A setting that is on or off. */
    fun switch(title: String, note: String, value: KMutableProperty0<Boolean>, most: Float = MOST): Row {
        val switch = Switch(kit, value.get())
        lateinit var row: Row
        row = Row(kit, title, note, switch, Switch.WIDTH, Switch.HEIGHT) {
            value.set(!value.get())
            switch.on = value.get()
            row.on = value.get()
        }
        row.on = value.get()
        return row(row, most)
    }

    /** A setting with a few short choices next to each other. */
    fun <T> choice(title: String, note: String, value: KMutableProperty0<T>, options: List<Pair<String, T>>, pad: Float = 12f, most: Float = MOST): Row {
        val segments = Segments(kit, options.map { it.first }, options.indexOfFirst { it.second == value.get() }, pad = pad) { value.set(options[it].second) }
        return row(Row(kit, title, note, segments, segments.wide, segments.tall), most)
    }

    /** One line with a ring for each choice. The lines have a title, a note and the value. */
    fun <T> options(value: KMutableProperty0<T>, options: List<Triple<String, String, T>>, most: Float = MOST): List<Row> {
        val rings = options.map { Ring(kit, it.third == value.get()) }
        val rows = ArrayList<Row>()
        fun show() = options.forEachIndexed { i, option ->
            rings[i].on = option.third == value.get()
            rows[i].on = rings[i].on
        }
        options.forEachIndexed { i, (title, note, own) ->
            rows += row(Row(kit, title, note, rings[i], Ring.SIZE, Ring.SIZE) {
                value.set(own)
                show()
            }, most)
        }
        show()
        return rows
    }

    /** A number between two buttons. [print] writes it, [step] changes it by -1 or 1 steps. */
    fun <T> stepper(title: String, note: String, value: KMutableProperty0<T>, less: String, more: String, print: (T) -> String, most: Float = MOST, step: (T, Int) -> T): Row {
        lateinit var stepper: Stepper
        fun go(by: Int) {
            value.set(step(value.get(), by))
            stepper.value = print(value.get())
        }
        stepper = Stepper(kit, print(value.get()), less, more, { go(-1) }, { go(1) })
        return row(Row(kit, title, note, stepper, Stepper.WIDTH, Stepper.HEIGHT), most)
    }

    /** A line that opens or does something. */
    fun link(title: String, note: String = "", icon: Glyph = Glyph.CHEVRON, most: Float = MOST, tap: () -> Unit): Row =
        row(Row(kit, title, note, Icon(kit, icon, 30f, P.muted, if (icon == Glyph.CHEVRON) 2.2f else 1.9f), 30f, 30f, tap), most)

    companion object {
        /** The width a column with controls needs. */
        const val LEAST = 400f

        /** How high a row gets at most. */
        const val MOST = 112f
    }
}

/**
 * One line of a page: a title, a note under it, and on the right a control of the given size. With
 * [tap] the whole line is a button.
 */
class Row(
    kit: Kit, title: String, note: String = "", private val control: View? = null,
    private val controlWide: Float = 0f, private val controlHigh: Float = 0f, tap: (() -> Unit)? = null,
) : Tap(kit) {
    private val name = add(Label(kit, 25f, Weight.SEMIBOLD, 30f, P.fg, maxLines = 2, least = 21f))
    private val note = add(Label(kit, 19f, Weight.REGULAR, 24f, P.muted, maxLines = 2, least = 17f))
    private val paint = Paint().apply { color = P.line }

    /** For lines that are on or off, so that a screen reader can say it. */
    var on: Boolean? = null

    var title by name::text

    /** The note under the title. */
    var hint: String
        get() = note.text
        set(value) {
            note.text = value
            describe()
            rearrange()
        }

    init {
        isClickable = tap != null
        isFocusable = tap != null
        overhang = 14f
        if (tap != null) onTap(tap)
        if (control != null) add(control)
        name.text = title
        hint = note
    }

    private fun describe() {
        contentDescription = if (isClickable) listOf(name.text, note.text).filter(String::isNotEmpty).joinToString(". ") else null
    }

    private fun textWide(width: Float) = width - if (control == null) 0f else controlWide + 16
    private fun textHigh(width: Float) = name.tall(textWide(width)) + if (note.text.isEmpty()) 0f else 2 + note.tall(textWide(width))

    /** The height the line needs. */
    fun high(width: Float) = maxOf(textHigh(width), controlHigh) + 28

    override fun arrange(w: Float, h: Float) {
        val wide = textWide(w)
        val top = (h - textHigh(w)) / 2
        val nameHigh = name.tall(wide)
        name.at(0f, top, wide, nameHigh)
        note.at(0f, top + nameHigh + 2, wide, note.tall(wide))
        control?.at(w - controlWide, (h - controlHigh) / 2, controlWide, controlHigh)
    }

    override fun drawContent(canvas: Canvas) = canvas.drawRect(0f, 0f, width.toFloat(), maxOf(1f, Math.round(kit.k).toFloat()), paint)

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = on != null
        info.isChecked = on == true
    }
}
