package me.ri3d.welle.screen

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Field
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Tap
import me.ri3d.welle.ui.Weight

private val P = Palette.SETTINGS

/** Puts a control in the middle of a space that is higher, such as the header of a page. */
fun View.centred(kit: Kit, high: Float) = Board(kit).also { space ->
    space.add(this)
    space.arranged { w, h -> this@centred.at(0f, (h - high) / 2, w, high) }
}

/**
 * A line to type in, for a name or for an address on the web. [done] is what the last key of the keyboard does. Without
 * it that key leads to the next field, see [leadTo].
 */
class WebField(kit: Kit, hint: String, text: String, isAddress: Boolean = false, done: (() -> Unit)? = null) : Board(kit) {
    private val keyboard = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    val input = add(Field(kit, P, hint, 20f, 27f, 28f, done = done))
    val text get() = input.text.toString()

    /** Runs when the text changes. */
    var typed: () -> Unit = {}

    /** What the last key of the keyboard promises, one of the actions of [EditorInfo]. */
    var action: Int
        get() = input.imeOptions and EditorInfo.IME_MASK_ACTION
        set(value) { input.imeOptions = input.imeOptions - action + value }

    init {
        input.setHintTextColor(Tap.mix(P.ground, P.fg, .74f))
        if (isAddress) input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        input.setText(text)
        input.setSelection(text.length)
        // Otherwise Android would put the cursor into the first field of a page that just opened.
        input.isFocusableInTouchMode = false
        input.setOnFocusChangeListener { _, focused -> input.isFocusableInTouchMode = focused }
        input.setOnClickListener { enter() }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable) = typed()
        })
    }

    /** Begins to type here. */
    fun enter() {
        input.isFocusableInTouchMode = true
        input.requestFocus()
        keyboard.showSoftInput(input, 0)
    }

    /** Takes the keyboard away. A knob stays where it is. */
    fun leave() {
        keyboard.hideSoftInputFromWindow(windowToken, 0)
        if (isInTouchMode) input.clearFocus()
    }

    /** Which field the keyboard goes on to. */
    fun leadTo(next: WebField) = input.setOnEditorActionListener { _, _, _ ->
        next.enter()
        true
    }

    override fun arrange(w: Float, h: Float) = input.at(0f, 0f, w, h)

    companion object {
        const val HTTPS = "https://"
    }
}

/** Shows what is chosen, and opens the choices. */
class WebSelect(kit: Kit, private val name: String, tap: () -> Unit) : Tap(kit) {
    private val label = add(Label(kit, 27f, Weight.SEMIBOLD, color = P.fg, middle = true, least = 20f))
    private val arrow = add(Icon(kit, Glyph.CHEVRON_DOWN, 28f, P.fg, 2.2f))

    var text: String
        get() = label.text
        set(value) {
            label.text = value
            contentDescription = "$name: $value"
        }

    init {
        plate(P.ground, P.edge, 20f)
        onTap(tap)
    }

    override fun arrange(w: Float, h: Float) {
        val pad = if (w < 240) 20f else 28f
        label.at(pad, 0f, w - 2 * pad - 38, h)
        arrow.at(w - pad - 28, (h - 28) / 2, 28f, 28f)
    }
}

/** Something to fill in, with its name above it. */
class WebNamed(kit: Kit, name: String, private val control: Board) : Board(kit) {
    private val label = add(Label(kit, 21f, Weight.MEDIUM, 28f, P.muted)).also { it.text = name }

    init {
        add(control)
        if (Build.VERSION.SDK_INT >= 17 && control is WebField) link(control.input)
    }

    /** So that a screen reader says the name with the field. */
    @TargetApi(17)
    private fun link(field: View) {
        field.id = View.generateViewId()
        label.labelFor = field.id
    }

    override fun arrange(w: Float, h: Float) {
        label.at(0f, 0f, w, 28f)
        control.at(0f, 36f, w, h - 36)
    }

    companion object {
        const val HIGH = 112f
    }
}

/**
 * Fields beside each other with the button that takes what is typed, and under them what is wrong with it and what
 * is good to know. Each field comes with its share of the width.
 */
class WebForm(kit: Kit, private val fields: List<Pair<WebNamed, Float>>, private val key: Key, note: String) : Board(kit) {
    private val wrong = add(Label(kit, 23f, Weight.REGULAR, 30f, Palette.DANGER_TEXT, maxLines = 2))
    private val note = add(Label(kit, 23f, Weight.REGULAR, 31f, P.muted, maxLines = 4)).also { it.text = note }

    /** What is wrong, or empty. */
    var complaint: String
        get() = wrong.text
        set(value) {
            if (value == wrong.text) return
            wrong.text = value
            rearrange()
        }

    init {
        for ((field) in fields) add(field)
        add(key)
        key.textSize = 27f
    }

    override fun arrange(w: Float, h: Float) {
        val keyWide = key.wide() + 80
        val gaps = GAP * (fields.size - 1)
        // Where the button would leave too little for the fields, it goes under them.
        val beside = w - GAP - keyWide - gaps >= LEAST * fields.size
        val room = (if (beside) w - GAP - keyWide else w) - gaps
        val shares = fields.sumOf { it.second.toDouble() }.toFloat()
        var x = 0f
        for ((field, share) in fields) {
            val wide = room * share / shares
            field.at(x, TOP, wide, WebNamed.HIGH)
            x += wide + GAP
        }
        var y = TOP + WebNamed.HIGH
        if (beside) key.at(w - keyWide, y - KEY, keyWide, KEY) else {
            key.at(0f, y + GAP, keyWide, KEY)
            y += GAP + KEY
        }
        wrong.at(0f, y + 14, w, wrong.tall(w))
        if (complaint.isNotEmpty()) y += 14 + wrong.tall(w)
        note.at(0f, y + 20, w, note.tall(w))
    }

    private companion object {
        const val TOP = 4f
        const val GAP = 14f
        const val KEY = 76f

        /** The width that a field needs on average. */
        const val LEAST = 400f
    }
}
