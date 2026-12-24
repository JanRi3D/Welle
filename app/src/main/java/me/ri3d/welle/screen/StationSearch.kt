package me.ri3d.welle.screen

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Field
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Icon
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Tap

/** The field for the name of a station. [changed] hears of every letter. */
class StationSearch(kit: Kit, p: Palette, private val changed: (String) -> Unit) : Board(kit) {
    private val input: Field = add(Field(kit, p, kit.text(R.string.stations_search), 22f, 29f, 90f, 8f, ::leave)).apply {
        // The plate also reaches under the cross.
        background = null
        setHintTextColor(Tap.mix(p.well, p.fg, .74f))
        contentDescription = kit.text(R.string.stations_search)
        // The field gets the focus only when it is tapped. Otherwise it would have it, and maybe a keyboard with it, as soon as the screen opens.
        isFocusableInTouchMode = false
        setOnClickListener { enter() }
        setOnFocusChangeListener { _, focused -> if (!focused) isFocusableInTouchMode = false }
    }
    private val glass = add(Icon(kit, Glyph.SEARCH, 36f, p.muted, 2f))
    private val clear = add(Key(kit)).apply {
        icon = Glyph.CROSS
        stroke = 2.2f
        ink = p.fg
        radius = 22f
        contentDescription = kit.text(R.string.stations_clear)
        visibility = View.GONE
        onTap(::empty)
    }
    private val keyboard get() = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    /** What is in the field. */
    var text: String
        get() = input.text.toString()
        set(value) {
            if (value == text) return
            input.setText(value)
            input.setSelection(input.length())
        }

    init {
        fill = p.well
        border = p.edge
        radius = 22f
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(old: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(now: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(now: Editable) {
                clear.visibility = if (now.isEmpty()) View.GONE else View.VISIBLE
                rearrange()
                changed(now.toString())
            }
        })
    }

    override fun arrange(w: Float, h: Float) {
        // Side by side, or a knob would not find the cross.
        input.at(0f, 0f, if (clear.visibility == View.VISIBLE) w - h else w, h)
        glass.at(30f, (h - 36) / 2, 36f, 36f)
        clear.at(w - h, 0f, h, h)
    }

    private fun enter() {
        input.isFocusableInTouchMode = true
        input.requestFocus()
        keyboard.showSoftInput(input, 0)
    }

    private fun empty() {
        // The cross goes away, and a knob goes on from the field.
        if (clear.isFocused) input.requestFocus()
        text = ""
    }

    /** Puts the keyboard away. */
    fun leave() {
        if (!input.isFocused) return
        keyboard.hideSoftInputFromWindow(input.windowToken, 0)
        // A knob goes on from here.
        if (isInTouchMode) input.clearFocus()
    }
}
