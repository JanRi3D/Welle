package me.ri3d.welle.screen

import android.view.View
import me.ri3d.welle.R
import me.ri3d.welle.data.Song
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Board
import me.ri3d.welle.ui.Glyph
import me.ri3d.welle.ui.Grid
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Weight

/** The songs that were kept, the newest first. [count] is how many there are at the beginning. */
class StationSongs(kit: Kit, private val p: Palette, width: Float, count: Int, private val forget: (Song) -> Unit) : Board(kit), StationPage {
    // Two columns only where long titles still fit.
    private val columns = if (width < 1300) 1 else 2

    // Four rows fill the window. If there are more, they are a little lower, so that one can see that they go on below.
    private val high = if (count > 4 * columns) 124f else 132f
    private val grid = add(Grid<Song, Card>(kit, columns, 12f, high, { Card() }) { card, song -> card.show(song) }).apply {
        setPadding(0, 0, 0, Math.round(kit.px(20f)))
        clipToPadding = false
    }
    private val nothing = add(Label(kit, 32f, Weight.MEDIUM, 42f, p.fg)).also { it.text = kit.text(R.string.stations_no_songs) }
    private lateinit var times: StationSongTimes

    override val view get() = this
    override var first: Int
        get() = grid.firstVisiblePosition
        set(value) = grid.goTo(value)

    fun show(songs: List<Song>, now: Long) {
        times = StationSongTimes.of(kit, now)
        grid.change(songs)
        nothing.visibility = if (songs.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun arrange(w: Float, h: Float) {
        grid.at(0f, 0f, w, h)
        nothing.at(0f, 20f, w, 42f)
    }

    private inner class Card : Board(kit) {
        private val title = add(Label(kit, 32f, Weight.SEMIBOLD, 38f, p.fg, least = 25f))
        private val artist = add(Label(kit, 26f, Weight.MEDIUM, 32f, p.fg, least = 21f))
        private val note = add(Label(kit, 22f, Weight.MEDIUM, 29f, p.muted, least = 18f))
        private val bin = add(Key(kit)).apply {
            icon = Glyph.BIN
            iconSize = 34f
            stroke = 1.8f
            ink = p.muted
            radius = 22f
            onTap { song?.let(forget) }
        }
        private var song: Song? = null

        init {
            fill = p.stationPlate
            radius = 22f
        }

        fun show(song: Song) {
            this.song = song
            title.text = song.title
            artist.text = song.artist
            note.text = listOf(song.station, times.of(song.at)).filter { it.isNotEmpty() }.joinToString(" · ")
            bin.contentDescription = kit.text(R.string.stations_remove, song.title)
            rearrange()
        }

        override fun arrange(w: Float, h: Float) {
            val lines = listOf(title, artist, note).filter { it.text.isNotEmpty() }
            var y = (h - lines.sumOf { it.line.toDouble() }.toFloat()) / 2
            for (label in lines) {
                label.at(28f, y, w - 28 - 114, label.line)
                y += label.line
            }
            bin.at(w - 114, 0f, 114f, h)
        }
    }
}
