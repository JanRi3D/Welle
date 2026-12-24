package me.ri3d.welle.screen

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Station
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Scroll
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The presets on tiles, each at its place. To put them in another order one drags a tile to its new
 * place while the others make room, or taps the tile and then the place.
 */
class StationTiles(
    kit: Kit, private val p: Palette, private val library: Library, private val perPage: Int, lifted: Int,
    private val play: (Station) -> Unit, private val ask: (Station) -> Unit,
) : Board(kit), StationPage {
    private val tiles = ArrayList<StationTile>()
    private val fit = StationNameFit(kit)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var ordering = false
    private var playing: String? = null

    /** The place of the preset that was tapped and waits for its new place, or -1. */
    var lifted = lifted
        private set
    private var grip: Grip? = null

    /** The tile that lies above the others, or -1. */
    private var front = -1

    /** The window onto the tiles, which may need more height than there is. */
    private val scroll = Scroll(kit, this) { width -> grid(width).run { tall(high(this)) } + BELOW }

    /** A finger on a [preset]. As soon as it moves it drags the tile. */
    private class Grip(val preset: String, val from: Int, val downX: Float, val downY: Float) {
        /** The place it is over. */
        var to = from
        var drags = false

        /** Where it is in the window. The tiles may scroll under it while it rests. */
        var x = 0f
        var y = 0f
    }

    init {
        isChildrenDrawingOrderEnabled = true
    }

    override val view: View get() = scroll
    override var first: Int
        get() = maxOf(0, tiles.indexOfFirst { it.bottom > scroll.scrollY })
        set(value) {
            // Before the first layout there is nothing to scroll.
            scroll.post { tiles.getOrNull(value)?.let { scroll.scrollTo(0, it.top) } }
        }

    fun show(places: Int, ordering: Boolean, playing: String?) {
        if (!ordering || tiles.size != places) letGo()
        if (tiles.size != places) {
            while (tiles.size > places) removeView(tiles.removeAt(tiles.lastIndex))
            while (tiles.size < places) tiles += add(StationTile(kit, p, fit, tiles.size, ::tapped, ask, library::clearSlot))
            scroll.refresh()
        }
        this.ordering = ordering
        this.playing = playing
        fill()
    }

    private fun fill() {
        val presets = library.presets
        // A scan in the background can take away what the finger holds.
        if (grip?.let { it.preset != presets[it.from] } == true) letGo()
        if (!ordering || lifted >= 0 && presets[lifted] == null) lifted = -1
        val held = grip?.takeIf { it.drags }?.from ?: lifted
        tiles.forEachIndexed { i, tile ->
            val station = library[presets[i]]
            tile.show(station, if (ordering) i == held else station != null && station.id == playing, ordering)
        }
    }

    /** While a preset waits for its new place, a knob goes from tile to tile and leaves out the crosses. */
    override fun focusSearch(focused: View, direction: Int): View? =
        (focused.parent as? StationTile)?.takeIf { lifted < 0 }?.next(focused, direction) ?: super.focusSearch(focused, direction)

    private fun tapped(place: Int) {
        val station = tiles[place].station
        when {
            !ordering -> station?.let(play)
            lifted == place -> lift(-1)
            lifted >= 0 -> move(lifted, place)
            station != null -> lift(place)
        }
    }

    private fun lift(place: Int) {
        lifted = place
        fill()
    }

    /** Puts a preset at another place, or back at its own. All tiles glide there from where they are. */
    private fun move(from: Int, to: Int) {
        val x = tiles.map { it.x }
        val y = tiles.map { it.y }
        grip = null
        lifted = -1
        front = to
        if (from == to) fill() else library.movePreset(from, to)
        for (i in x.indices) {
            val tile = tiles.getOrNull(StationPlaceGrid.after(i, from, to)) ?: continue
            tile.animate().cancel()
            tile.translationX = x[i] - tile.left
            tile.translationY = y[i] - tile.top
            if (tile.translationX != 0f || tile.translationY != 0f) tile.animate().translationX(0f).translationY(0f).setDuration(GLIDE_MS)
        }
    }

    // Dragging

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // While a preset waits for its new place, a finger that moves looks for that place.
                val at = if (ordering && lifted < 0) placeAt(event.x, event.y) else -1
                grip = tiles.getOrNull(at)?.station?.let { Grip(it.id, at, event.x, event.y) }
                if (grip != null) parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> grip?.let {
                if (hypot(event.x - it.downX, event.y - it.downY) < slop) return false
                it.drags = true
                front = it.from
                tiles[it.from].animate().cancel()
                fill()
                follow(it, event)
                removeCallbacks(creep)
                postOnAnimation(creep)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> grip = null
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val grip = grip ?: return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> follow(grip, event)
            MotionEvent.ACTION_UP -> move(grip.from, grip.to)
            // Of several fingers the first one holds the tile.
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) move(grip.from, grip.to)
            MotionEvent.ACTION_CANCEL -> move(grip.from, grip.from)
        }
        return true
    }

    private fun follow(grip: Grip, event: MotionEvent) {
        grip.x = event.x
        grip.y = event.y - scroll.scrollY
        follow(grip)
    }

    /** The tile stays under the finger, and the others make room at the place where it is. */
    private fun follow(grip: Grip) {
        val y = grip.y + scroll.scrollY
        tiles[grip.from].translationX = grip.x - grip.downX
        tiles[grip.from].translationY = y - grip.downY
        val over = placeAt(grip.x, y)
        if (over < 0 || over == grip.to) return
        val before = grip.to
        grip.to = over
        tiles.forEachIndexed { i, tile ->
            val to = StationPlaceGrid.after(i, grip.from, over)
            if (i == grip.from || to == StationPlaceGrid.after(i, grip.from, before)) return@forEachIndexed
            tile.animate().translationX((tiles[to].left - tile.left).toFloat()).translationY((tiles[to].top - tile.top).toFloat()).setDuration(GLIDE_MS)
        }
    }

    /** Scrolls while a tile is held near the upper or lower edge of the window, the faster the nearer. */
    private val creep = object : Runnable {
        override fun run() {
            val grip = grip ?: return
            val zone = kit.px(EDGE)
            val near = if (grip.y < zone) grip.y - zone else maxOf(0f, grip.y - scroll.height + zone)
            if (near != 0f) {
                scroll.scrollBy(0, (near.coerceIn(-zone, zone) * SPEED).roundToInt())
                follow(grip)
            }
            postOnAnimation(this)
        }
    }

    private fun placeAt(x: Float, y: Float) = tiles.indexOfFirst { x >= it.left && x < it.right && y >= it.top && y < it.bottom }

    /** All tiles are at their own places again, without a glide. */
    private fun letGo() {
        grip = null
        front = -1
        for (tile in tiles) {
            tile.animate().cancel()
            tile.translationX = 0f
            tile.translationY = 0f
        }
    }

    override fun onDetachedFromWindow() {
        letGo()
        super.onDetachedFromWindow()
    }

    private fun grid(width: Float) = StationPlaceGrid(perPage, tiles.size, width)

    /** The height of a tile: three rows fill the window. If there are more, they are a little lower, so that one can see that they go on below. */
    private fun high(grid: StationPlaceGrid) = if (grid.rows > 3) 164f else 536f / 3

    override fun arrange(w: Float, h: Float) {
        val grid = grid(w)
        val high = high(grid)
        tiles.forEachIndexed { i, tile -> tile.at(grid.x(i), grid.y(i, high), grid.wide, high) }
    }

    override fun getChildDrawingOrder(count: Int, i: Int) = when {
        front !in 0 until count || i < front -> i
        i == count - 1 -> front
        else -> i + 1
    }

    private companion object {
        const val BELOW = 18f
        const val EDGE = 70f

        /** The part of the way into the edge that the tiles scroll in a frame. */
        const val SPEED = .25f
        const val GLIDE_MS = 180L
    }
}
