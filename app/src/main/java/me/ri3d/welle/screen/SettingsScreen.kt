package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Weight

/**
 * The frame of all pages of the settings: the list of pages on the left, the title with its buttons
 * on top, and under it the page itself. A page fills in [columns], or [body] if it is made differently.
 *
 * With [leave] the title has an arrow in front of it, for pages that belong to another page.
 */
abstract class SettingsScreen(host: Host, private val page: Page, title: String, leave: (() -> Unit)? = null) : Screen(host) {
    protected val P = Palette.SETTINGS
    private val frame = Board(host.kit).apply { fill = P.sky }
    override val view: View get() = frame
    override val sides get() = P.ground to P.sky

    /** Less than the wide screen of the design: less space around the page and fewer columns. */
    protected val narrow = host.width / host.kit.k < 1500
    private val side = if (narrow) 32f else 56f

    /** The page under the title. */
    protected val body = Board(host.kit)

    private val name: View = if (leave == null) Label(kit, 46f, Weight.SEMIBOLD, color = P.fg, middle = true, least = 30f).apply { text = title }
    else Key(kit).apply {
        icon = Glyph.ARROW_BACK
        iconSize = 38f
        text = title
        textSize = 46f
        gap = 18f
        start = 0f
        overhang = 14f
        ink = P.fg
        onTap(leave)
    }
    private val home = plainKey(text(R.string.radio_home), Glyph.HOME) { host.home() }
    private lateinit var here: Key
    private val beside = ArrayList<Pair<View, Float>>()

    init {
        val nav = frame.add(navigation())
        frame.add(name)
        frame.add(home)
        frame.add(body)
        frame.arranged { w, h ->
            nav.at(0f, 0f, NAV, h)
            val left = NAV + side
            val right = w - side
            // Where it gets tight, Home keeps only its icon and then the others give way.
            val wanted = beside.sumOf { it.second + 16.0 }.toFloat()
            val nameWide = when (name) {
                is Label -> name.wide()
                is Key -> name.wide()
                else -> 0f
            } + 2
            val short = beside.isNotEmpty() && nameWide + 16 + wanted + HOME > right - left
            home.text = if (short) "" else text(R.string.radio_home)
            home.contentDescription = text(R.string.radio_home)
            val homeWide = if (short) HEAD else HOME
            home.at(right - homeWide, TOP, homeWide, HEAD)
            val part = minOf(1f, (right - left - nameWide - 16 - homeWide - 16 * beside.size) / (wanted - 16 * beside.size))
            var x = right - homeWide
            for ((view, wide) in beside.asReversed()) {
                x -= 16 + wide * part
                view.at(x, TOP, wide * part, HEAD)
            }
            name.at(left, TOP, x - 16 - left, HEAD)
            body.at(left, TOP + HEAD, right - left, h - TOP - HEAD - BOTTOM)
        }
    }

    private fun navigation() = Board(kit).apply {
        fill = P.ground
        val back = add(Key(kit)).apply {
            icon = Glyph.ARROW_BACK
            iconSize = 32f
            stroke = 1.8f
            text = text(R.string.radio_settings)
            textSize = 28f
            gap = 14f
            start = 12f
            ink = P.fg
            radius = 18f
            onTap { host.radio() }
        }
        val names = kit.texts(R.array.settings_pages)
        val keys = Page.entries.map { page -> add(pageKey(page, names[page.ordinal])) }
        arranged { w, _ ->
            back.at(16f, TOP, w - 16, HEAD)
            keys.forEachIndexed { i, key -> key.at(16f, TOP + HEAD + 10 + i * ITEM, w - 16, ITEM) }
        }
    }

    /** The list of pages keeps the focus, so that a knob can go on from one page to the next. */
    override fun focus() {
        here.requestFocus()
    }

    private fun pageKey(page: Page, name: String) = Key(kit).apply {
        val here = page == this@SettingsScreen.page
        if (here) this@SettingsScreen.here = this
        icon = ICONS[page.ordinal]
        iconSize = 28f
        stroke = 1.7f
        text = name
        textSize = 24f
        weight = if (here) Weight.SEMIBOLD else Weight.MEDIUM
        gap = 16f
        start = 16f
        ink = if (here) P.fg else P.muted
        fill = if (here) P.sky else 0
        radius = 18f
        openRight = true
        isSelected = here
        onTap { host.swap(if (page == Page.WEB) Place.Web() else Place.Settings(page)) }
    }

    protected fun text(id: Int, vararg args: Any) = kit.text(id, *args)

    /** Puts something next to the Home button, on the left of it. [wide] is the width it wants. */
    protected fun <V : View> head(view: V, wide: Float): V {
        beside += view to wide
        frame.add(view)
        frame.rearrange()
        return view
    }

    /** Fills the page with columns, see [Columns]. */
    protected fun columns(vararg columns: Column) {
        val all = Columns(kit, columns.toList(), if (narrow) 40f else 56f)
        val scroll = body.add(Scroll(kit, all, all::high))
        body.arranged { w, h -> scroll.at(0f, 0f, w, h) }
    }

    /** A dark button with a border. */
    protected fun plainKey(text: String, icon: Glyph? = null, tap: () -> Unit) = Key(kit).apply {
        plate(P.ground, P.edge, 20f)
        this.icon = icon
        this.text = text
        iconSize = 30f
        textSize = 26f
        gap = 14f
        ink = P.fg
        onTap(tap)
    }

    /** The button that does what the page is for: light, with dark letters. */
    protected fun strongKey(text: String, icon: Glyph? = null, tap: () -> Unit) = plainKey(text, icon, tap).apply {
        plate(P.fg, 0, 20f)
        ink = P.ground
    }

    private companion object {
        const val NAV = 264f
        const val ITEM = 57f
        const val TOP = 24f
        const val HEAD = 72f
        const val BOTTOM = 28f
        const val HOME = 168f

        /** In the order of [Page]. */
        val ICONS = listOf(
            Glyph.SLIDERS, Glyph.SCAN, Glyph.WHEEL, Glyph.PICTURE, Glyph.SOUND, Glyph.LOOK, Glyph.STAR, Glyph.GLOBE, Glyph.SAVE, Glyph.INFO,
        )
    }
}
