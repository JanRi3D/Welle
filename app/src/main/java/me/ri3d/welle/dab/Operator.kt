package me.ri3d.welle.dab

import me.ri3d.welle.audio.Sink
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/**
 * Works the adapter.
 *
 * However quickly the wishes follow each other, the adapter gets one command at a time, with the pause it needs in
 * between, and ends up at the last wish. A wish outlives the adapter: the next one takes it up.
 *
 * The operator also sees to it that something comes of a wish. If there is reception but no sound, it tunes once more.
 * If that does not help or there is no reception, it has the adapter started afresh with [restart]. As long as that
 * changes nothing, it tries more and more rarely.
 */
internal class Operator(private val loop: Loop, private val restart: () -> Unit) {

    private sealed class Wish {
        object Silence : Wish()

        class Play(val station: Station, val spot: Spot, val programme: Programme) : Wish() {
            fun isFor(station: Station, spot: Spot) =
                station.sid == this.station.sid && spot.khz == this.spot.khz && spot.ensembleId == this.spot.ensembleId
        }

        class Scan(val from: Int) : Wish()
    }

    private var wish: Wish = Wish.Silence
    private var adapter: Adapter? = null

    /** What the adapter is told to do. Silence also while it still brings something to its end. */
    private var doing: Wish = Wish.Silence
    private var ending: Wish? = null

    /** When the adapter takes the next command. */
    private var freeAt = 0L
    private var cancelStep = {}

    /** The channel the adapter is on, 0 if none in particular. */
    var khz = 0
        private set

    /** The adapter has said that it plays something there. */
    private var hasStarted = false

    private var cancelWatch = {}
    private var quietSince = 0L
    private var frames = 0
    private var wasHeard = false
    private var isLocked = false

    /** How often a station with reception was helped along since it was last heard. */
    private var tries = 0

    /** Since when there is no reception, on whatever channel, and how often the adapter was started afresh because of that. */
    private var deafSince = 0L
    private var deafTries = 0

    val isAtWork get() = adapter != null

    /** The adapter plays or is about to play what is wished, or scans if that is wished. */
    val isPlaying get() = doing is Wish.Play && doing === wish
    val isScanning get() = doing is Wish.Scan && doing === wish

    /** The adapter plays on the channel that is wished, so what it tells about that channel is meant. */
    val isTuned get() = hasStarted && (wish as? Wish.Play)?.spot?.khz == khz

    /** Takes over an adapter that is ready. */
    fun start(adapter: Adapter) {
        this.adapter = adapter
        freeAt = loop.now
        deafSince = loop.now
        step()
    }

    /** The adapter is gone. */
    fun leave() {
        adapter = null
        doing = Wish.Silence
        ending = null
        khz = 0
        hasStarted = false
        isLocked = false
        cancelStep()
        cancelWatch()
    }

    fun play(station: Station, spot: Spot, sink: Sink) {
        // The adapter does not start a station twice, so one that still plays or still waits just gets the new sink.
        val same = listOf(doing, wish).firstNotNullOfOrNull { (it as? Wish.Play)?.takeIf { play -> play.isFor(station, spot) } }
        val programme = same?.programme ?: Programme()
        programme.playTo(sink)
        turnTo(Wish.Play(station, spot, programme))
    }

    fun stop() {
        if (wish is Wish.Play) turnTo(Wish.Silence)
    }

    fun scan(from: Int) = turnTo(Wish.Scan(from))

    fun stopScan() {
        if (wish is Wish.Scan) turnTo(Wish.Silence)
    }

    /** The adapter has ended a scan. */
    fun ready() {
        if (ending is Wish.Scan) goOn()
    }

    fun started(programme: Programme) {
        if ((doing as? Wish.Play)?.programme === programme) hasStarted = true
    }

    fun stopped(programme: Programme) {
        if ((ending as? Wish.Play)?.programme === programme) goOn()
    }

    /** Where the scan is; a lost adapter goes on from there. */
    fun scanning(index: Int) {
        if (!isScanning) return
        quietSince = loop.now
        if (index < Band.channels.size) {
            wish = Wish.Scan(index)
            doing = wish
        } else {
            wish = Wish.Silence
            end(SCAN_ENDS) {}
        }
    }

    fun signal(level: Int) {
        if (level > 0) {
            if (!isLocked) quietSince = loop.now
            deafSince = loop.now
            deafTries = 0
        }
        isLocked = level > 0
    }

    private fun turnTo(wish: Wish) {
        val old = (this.wish as? Wish.Play)?.programme
        val programme = (wish as? Wish.Play)?.programme
        if (old !== programme) {
            old?.playTo(null)
            wasHeard = false
            tries = 0
        }
        // It was silent on purpose, or it scanned, and that tells nothing about the reception here.
        if (old == null) {
            deafSince = loop.now
            deafTries = 0
        }
        this.wish = wish
        step()
    }

    private fun goOn() {
        ending = null
        freeAt = loop.now
        step()
    }

    private fun step() {
        cancelStep()
        val adapter = adapter ?: return
        val wish = wish
        val doing = doing
        if (wish is Wish.Play && wish.programme === (doing as? Wish.Play)?.programme) this.doing = wish
        if (this.doing === wish) return

        val wait = freeAt - loop.now
        if (wait > 0) {
            cancelStep = loop.later(wait) { step() }
            return
        }

        ending = null
        when {
            doing is Wish.Scan -> end(SCAN_ENDS) { adapter.stopScan() }
            wish is Wish.Play -> play(wish, adapter)
            doing is Wish.Play -> end(STATION_ENDS) { adapter.stop() }
            wish is Wish.Scan -> {
                adapter.scan(wish.from)
                this.doing = wish
                khz = 0
                hasStarted = false
                watchLater()
            }
        }
    }

    private fun play(wish: Wish.Play, adapter: Adapter) {
        adapter.play(wish.station, wish.spot, wish.programme)
        doing = wish
        freeAt = loop.now + if (wish.spot.khz == khz) NEIGHBOUR_TAKES else CHANNEL_TAKES
        if (wish.spot.khz != khz) hasStarted = false
        khz = wish.spot.khz
        frames = wish.programme.frames
        watchLater()
    }

    /** The adapter gets its next command when it has told that it is through, or after [patience]. */
    private fun end(patience: Long, command: () -> Unit) {
        cancelWatch()
        ending = doing
        doing = Wish.Silence
        freeAt = loop.now + patience
        command()
        step()
    }

    private fun watchLater() {
        cancelWatch()
        quietSince = loop.now
        cancelWatch = loop.later(WATCH) { watch() }
    }

    private fun watch() {
        cancelWatch = loop.later(WATCH) { watch() }
        val programme = (doing as? Wish.Play)?.programme
        if (programme != null && programme.frames != frames) {
            frames = programme.frames
            quietSince = loop.now
            wasHeard = true
            tries = 0
            return
        }

        val isDue = when {
            programme == null -> loop.now - quietSince >= SCAN_HANGS
            isLocked -> loop.now - quietSince >= NOTHING_COMES shl minOf(tries / 2, 4)
            else -> isDeaf()
        }
        if (!isDue) return
        quietSince = loop.now
        when {
            programme == null -> restart()
            !isLocked -> {
                deafSince = loop.now
                deafTries++
                restart()
            }
            tries++ % 2 == 0 -> adapter?.retune(khz)
            else -> restart()
        }
    }

    /**
     * No reception most likely means that there is none here, and starting afresh would only make the adapter forget what
     * it knows about the ensemble. So the patience grows even while a radio looks for its station on one channel after
     * the other.
     */
    private fun isDeaf(): Boolean {
        val patience = if (wasHeard) NO_RECEPTION shl minOf(deafTries, 2) else NOTHING_COMES shl minOf(deafTries, 4)
        return loop.now - deafSince >= patience && loop.now - quietSince >= NOTHING_COMES
    }

    private companion object {
        // All in milliseconds. The first four are what the library was seen to need.
        const val CHANNEL_TAKES = 700L
        const val NEIGHBOUR_TAKES = 150L
        const val STATION_ENDS = 400L
        const val SCAN_ENDS = 3000L

        const val WATCH = 3000L
        const val NOTHING_COMES = 15_000L
        const val NO_RECEPTION = 90_000L
        const val SCAN_HANGS = 60_000L
    }
}
