package me.ri3d.welle.demo

import android.graphics.Bitmap
import android.view.KeyEvent
import me.ri3d.welle.data.Accent
import me.ri3d.welle.data.Backup
import me.ri3d.welle.data.Backups
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.Daytime
import me.ri3d.welle.data.Folder
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.Logos
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.data.Storage
import me.ri3d.welle.look.Looks
import me.ri3d.welle.look.Palette
import me.ri3d.welle.look.Skies
import me.ri3d.welle.look.Theme
import me.ri3d.welle.look.ThemeFile
import me.ri3d.welle.look.ThemeSet
import me.ri3d.welle.net.DataMeter
import me.ri3d.welle.net.Playlist
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.Usage
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.radio.Radio
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.ScanState
import me.ri3d.welle.radio.Status
import me.ri3d.welle.system.Wheel
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Answers every button at once, as the artboards do. */
class FakeRadio(private val world: World) : Radio {
    override var state = RadioState()
        private set
    override val changes = Changes<RadioState>()

    fun set(next: RadioState) {
        state = next
        changes.tell(next)
    }

    override fun play(station: Station) = set(world.playing(station))
    override fun play() = set(state.copy(on = true, status = Status.NONE))
    override fun pause() = set(state.copy(on = false, status = Status.PAUSED))
    override fun toggle() = if (state.on) pause() else play()
    override fun next() = step(1)
    override fun previous() = step(-1)
    override fun back() = set(state.copy(behind = minOf(state.kept, state.behind + 30)))
    override fun live() = set(state.copy(behind = 0, on = true, status = Status.NONE))
    override fun skipTraffic() = set(state.copy(traffic = null))
    override fun search() = Unit
    override fun start() = Unit
    override fun networkCame() = Unit
    override fun close() = set(state.copy(on = false))

    override fun setScanMode(mode: ScanMode) = scan { copy(mode = mode) }
    override fun startScan() = scan { ScanState(ScanPhase.RUNNING, mode) }
    override fun pauseScan() = scan { copy(phase = ScanPhase.PAUSED) }
    override fun continueScan() = scan { copy(phase = ScanPhase.RUNNING) }
    override fun discardScan() = scan { ScanState(mode = mode) }

    override fun spectrum(into: FloatArray): Boolean {
        if (!state.on) return false
        // The heights of the bars in the design, turned into levels.
        for (i in into.indices) into[i] = (((30 + abs(sin(i * 1.7 + 1) * 74 + cos(i * .62) * 66)) * 1.3 - 10) / 205).toFloat()
        return true
    }

    private fun scan(change: ScanState.() -> ScanState) = set(state.copy(scan = state.scan.change()))

    private fun step(by: Int) {
        val saved = world.library.presets.mapNotNull { world.library[it] }
        val here = saved.indexOfFirst { it.id == state.station?.id }
        play(saved[if (here < 0) (if (by > 0) 0 else saved.size - 1) else (here + by + saved.size) % saved.size])
    }
}

class FakeLooks : Looks {
    override val changes = Changes<Palette>()
    override var isNight = false
    var accent = Accent.AMBER
        set(value) { field = value; changes.tell(palette) }

    /** "night", "dawn", "day" and "dusk", or a set of one of the themes from files, such as "Walnut". */
    var sky = "night"
        set(value) { field = value; changes.tell(palette) }

    override val palette: Palette get() = skies[sky]?.with(accent) ?: files.flatMap { it.sets }.first { it.name == sky }.palette

    private val skies = mapOf("night" to Skies.NIGHT, "dawn" to Skies.DAWN, "day" to Skies.DAY, "dusk" to Skies.DUSK)

    override fun preview(daytime: Daytime, theme: Theme): Palette = if (!theme.builtIn) {
        theme.sets[if (daytime == Daytime.NIGHT || daytime == Daytime.DUSK) theme.night else theme.day].palette
    } else when (daytime) {
        Daytime.NIGHT -> Skies.NIGHT
        Daytime.DAWN, Daytime.DEVICE -> Skies.DAWN
        Daytime.DAY, Daytime.SUN -> Skies.DAY
        Daytime.DUSK -> Skies.DUSK
    }.with(accent)

    private val files = listOf(
        Theme(
            "classic-dials", "Classic Dials",
            listOf(
                set("Walnut", "#2A2019 #1D1510 #F6ECD6 #C2B08F #382E26 #4A3A2B #F2542D #1A0500"),
                set("Racing green", "#1B3728 #12281D #F6ECD6 #B9BFA6 #2A4434 #2C4A39 #F2542D #1A0500"),
                set("Navy", "#1F2F47 #152235 #F6ECD6 #B0B9C6 #2E3C51 #33455F #F2542D #1A0500"),
                set("Ivory", "#EADFC9 #D9CCB4 #1E140B #4F3F2A #DCD1BC #93815F #B3200C #FFFFFF", light = true),
            ),
            day = 3, night = 0,
        ),
        Theme(
            "night-flight", "Night Flight",
            listOf(
                set("Ion", "#0B1A33 #04070E #EAF6FF #8DAAC2 #0A1526 #22405E #3FD8FF #00141D"),
                set("Aurora", "#08261F #030A08 #EBFFF7 #8DB5A6 #081A15 #1F4A3D #4DF0B0 #00180F"),
                set("Plasma", "#231038 #09050F #F8EFFF #B39CC6 #170C24 #44285E #E58AFF #1D0029"),
                set("Dawn", "#D6E6F2 #F4F8FB #0A1C2B #44596B #E7F0F6 #A9C1D3 #00617E #FFFFFF", light = true),
            ),
            day = 0, night = 0,
        ),
    )

    override var themes = listOf(Theme(Theme.HORIZON, "Horizon", emptyList(), 0, 0)) + files
    override var theme: Theme = themes[0]
    override fun read(file: PickedFile, done: (ThemeFile) -> Unit) = done(ThemeFile.Good(files[1]))
    override fun add(theme: Theme) {
        themes = themes.filter { it.id != theme.id } + theme
        use(theme)
    }

    override fun use(theme: Theme) {
        this.theme = theme
        sky = if (theme.builtIn) "night" else theme.sets[theme.night].name
    }

    override fun remove(theme: Theme) {
        themes = themes.filter { it.id != theme.id }
        use(themes[0])
    }

    override fun choose(day: Int, night: Int) {
        val next = Theme(theme.id, theme.name, theme.sets, day, night)
        themes = themes.map { if (it.id == next.id) next else it }
        use(next)
    }

    override fun save(theme: Theme, done: (String?) -> Unit) = done(theme.id + ".json")

    private fun set(name: String, colours: String, light: Boolean = false): ThemeSet {
        val (sky, ground, fg, muted, well) = colours.split(' ').map(Palette::hex)
        val (edge, main, ink) = colours.split(' ').drop(5).map(Palette::hex)
        return ThemeSet(name, Palette(sky, ground, fg, muted, well, edge, edge, fg and 0xFFFFFF or (107 shl 24), main, ink, light))
    }
}

class FakeLogos : Logos {
    override val changes = Changes<String>()
    override val loadChanges = Changes<LogoLoad>()
    val pictures = HashMap<String, Bitmap>()
    override var load = LogoLoad()
        set(value) {
            field = value
            loadChanges.tell(value)
        }

    override fun get(station: Station) = pictures[station.id]
    override fun has(id: String) = id in pictures
    override fun set(id: String, picture: PickedFile, done: (Boolean) -> Unit) = done(false)
    override fun remove(id: String) {
        pictures.remove(id)
        changes.tell(id)
    }

    override fun download() = Unit
    override fun stopDownload() {
        load = load.copy(running = false)
    }

    override fun openPack(file: PickedFile, done: (Int?) -> Unit) = done(12)
    override fun savePack(done: (String?) -> Unit) = done("welle-logos.zip")
}

class FakeSearch : WebSearch {
    var hits: List<WebHit>? = emptyList()
    var playlist: Playlist? = null
    var tested: StreamInfo? = StreamInfo("MP3", 128)

    override fun find(name: String, country: String, genre: String, done: (List<WebHit>?) -> Unit) = done(hits)
    override fun open(address: String, done: (Playlist?) -> Unit) = done(playlist)
    override fun open(file: PickedFile, done: (Playlist?) -> Unit) = done(playlist)
    override fun test(station: Station, done: (StreamInfo?) -> Unit) = done(tested)
    override fun cancel() = Unit
}

class FakeMeter : DataMeter {
    override var month = Usage()
    override var lastMonth = Usage()
    override var since = 0L
    override var isOver = false
    override val changes = Changes<Usage>()
    override fun add(bytes: Long, forDab: Boolean) = Unit
}

class FakeWheel : Wheel {
    override val changes = Changes<Wheel>()
    private val keys = hashMapOf(
        Job.NEXT to KeyEvent.KEYCODE_MEDIA_NEXT,
        Job.PREVIOUS to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        Job.PAUSE to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        Job.KEEP to 87 + 1000,
    )
    override var learner: ((Int) -> Unit)? = null
    override fun keyFor(job: Job) = keys[job]
    override fun assign(job: Job, key: Int?) {
        keys.values.remove(key)
        if (key == null) keys.remove(job) else keys[job] = key
        changes.tell(this)
    }

    override fun swap() {
        val next = keys[Job.NEXT]
        assign(Job.NEXT, keys.remove(Job.PREVIOUS))
        assign(Job.PREVIOUS, next)
    }

    override fun jobOf(event: KeyEvent): Job? {
        learner?.let {
            it(event.keyCode)
            return null
        }
        return keys.entries.find { it.value == event.keyCode }?.key
    }
}

class FakeBackups : Backups {
    override var found: List<Backup> = emptyList()
    override val changes = Changes<List<Backup>>()
    override fun look() = Unit
    override fun save(toUsb: Boolean, done: (Boolean) -> Unit) = done(true)
    override fun check(file: PickedFile, done: (Backup?) -> Unit) = done(found.firstOrNull())
    override fun restore(backup: Backup, done: (Boolean) -> Unit) = done(true)
}

class FakeStorage : Storage {
    override var hasUsb = true
    override fun save(folder: Folder, name: String, type: String, write: (OutputStream) -> Unit, done: (String?) -> Unit) = done(name)
}

/** A file that is not there, for backups in lists. */
class NoFile(override val name: String) : PickedFile {
    override fun open() = throw java.io.FileNotFoundException(name)
}
