package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.FolderBrowser
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Align
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.Weight

/** Welle's own way to choose a file, for devices on which Android has none: through the folders of the device and of its sticks. */
class FilesScreen(host: Host, private val place: Place.Files) : Screen(host) {
    private val p = Palette.SETTINGS
    private val narrow = host.width / kit.k < 1500
    private val side = if (narrow) 32f else 56f
    private val columns = if (narrow) 2 else 3
    private val loop = MainLoop()
    private val way = place.kept as FilesScreenWay? ?: FilesScreenWay(FolderBrowser(app.context, place.endings, loop)).also { place.kept = it }

    private val title = Key(kit).apply {
        icon = Glyph.ARROW_BACK
        text = kit.text(R.string.files_title)
        textSize = 36f
        stroke = 1.8f
        gap = 16f
        start = INSET
        ink = p.fg
        radius = 20f
        onTap(::leave)
    }
    private val where = Label(kit, 25f, Weight.MEDIUM, 30f, p.muted, Align.END)
    private val only = Label(kit, 20f, Weight.REGULAR, 26f, p.muted, Align.END)
    private val message = Label(kit, 32f, Weight.MEDIUM, 42f, p.fg, maxLines = 2)
    private val grid = Grid(kit, columns, GAP, CARD, { FilesScreenCard(kit, p) }, FilesScreenCard::show)

    /** What the grid shows. */
    private var page: FolderBrowser.Page? = null
    private var leaving = false
    private var stopWaiting: () -> Unit = {}

    override val sides get() = p.sky to p.sky

    override val view = Board(kit).apply {
        fill = p.sky
        add(title)
        add(where)
        add(only)
        add(message)
        add(grid)
        arranged { w, h ->
            val wide = title.wide() + 2 * INSET + 4
            title.at(side - INSET, 24f, wide, 72f)
            val left = side + wide
            val high = if (only.text.isEmpty()) 30f else 56f
            where.at(left, 60 - high / 2, w - side - left, 30f)
            only.at(left, 90 - high / 2, w - side - left, 26f)
            message.at(side, TOP + 20 + if (grid.items.isEmpty()) 0f else CARD + GAP, w - 2 * side, 84f)
            grid.at(side, TOP, w - 2 * side, h - TOP)
        }
    }

    private val follow: (FolderBrowser.Page) -> Unit = { next ->
        stopWaiting()
        if (way.isLost) host.say(kit.text(R.string.files_lost))
        // Another look at the same folder leaves the list where it is.
        val isNew = grid.items.isEmpty() || page?.folder != next.folder
        show(next)
        if (isNew) {
            // The grid would look for its old position in the other folder.
            grid.adapter = grid.adapter
            begin(way.first)
        }
    }

    private val sticks = StickWatch(way::refresh)

    init {
        if (place.endings.isNotEmpty()) only.text = kit.text(R.string.files_only, place.endings.joinToString { "." + it.removePrefix(".") })
        grid.setPadding(0, 0, 0, Math.round(kit.px(24f)))
        grid.clipToPadding = false
        way.page?.let(::show)
        grid.setSelection(way.scrolled)
    }

    override fun shown() {
        way.changes += follow
        sticks.start(host.activity)
        if (grid.items.isEmpty()) ask(way::refresh) else way.refresh()
    }

    override fun hidden() {
        way.changes -= follow
        sticks.stop(host.activity)
        stopWaiting()
        way.scrolled = grid.firstVisiblePosition
    }

    override fun focus() {
        if (grid.items.isEmpty()) title.requestFocus() else begin(way.scrolled)
    }

    override fun back(): Boolean = !leaving && way.up()

    private fun show(next: FolderBrowser.Page) {
        page = next
        where.text = name(next)
        val entries = entries(next)
        grid.items = entries
        message.text = when {
            next.root == null && next.roots.isEmpty() -> kit.text(R.string.files_no_storage)
            entries.size == (if (next.hasUp) 1 else 0) -> kit.text(R.string.files_empty)
            else -> ""
        }
        view.rearrange()
    }

    private fun name(page: FolderBrowser.Page): String {
        val root = page.root ?: return ""
        val start = name(root, way.roots)
        return if (page.folder == root.folder) start else "$start › ${page.folder?.name}"
    }

    /** Several sticks are told apart by the names of their folders. */
    private fun name(root: FolderBrowser.Root, all: List<FolderBrowser.Root>): String {
        val title = kit.text(root.title)
        return if (all.count { it.title == root.title } > 1) "$title (${root.folder.name})" else title
    }

    private fun entries(page: FolderBrowser.Page) = ArrayList<FilesScreenCard.Entry>().apply {
        if (page.hasUp) add(FilesScreenCard.Entry(Glyph.ARROW_UP, kit.text(R.string.files_up)) { ask { way.up() } })
        for (root in page.roots) {
            val icon = if (root.title == R.string.app_usb_stick) Glyph.USB else Glyph.FOLDER
            add(FilesScreenCard.Entry(icon, name(root, page.roots)) { ask { way.open(root) } })
        }
        for (folder in page.folders) add(FilesScreenCard.Entry(Glyph.FOLDER, folder.name) { ask { way.open(folder) } })
        for (file in page.files) add(FilesScreenCard.Entry(Glyph.FILE, file.name) { pick(file) })
    }

    /** A slow stick can take a while to answer. Then a message says so. */
    private fun ask(question: () -> Unit) {
        stopWaiting()
        stopWaiting = loop.later(SLOW_MS) {
            grid.items = emptyList()
            message.text = kit.text(R.string.files_wait)
            view.rearrange()
        }
        question()
    }

    /** Brings a card on the screen, and a knob to it. The list stays at its start if it can, because the way up is there. */
    private fun begin(card: Int) {
        val inView = columns * ((host.height / kit.k - TOP) / (CARD + GAP)).toInt()
        if (card >= inView) grid.setSelection(card)
        grid.post { grid.getChildAt(card - grid.firstVisiblePosition)?.requestFocus() }
    }

    private fun leave() {
        leaving = true
        host.back()
    }

    private fun pick(file: PickedFile) {
        leave()
        place.picked(file)
    }

    private companion object {
        const val TOP = 120f
        const val CARD = 100f
        const val GAP = 12f
        const val INSET = 16f
        const val SLOW_MS = 400L
    }
}
