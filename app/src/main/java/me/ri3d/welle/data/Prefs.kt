package me.ri3d.welle.data

import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class Language { AUTO, ENGLISH, GERMAN }

/** Where the presets are on the radio screen, and how many a page has. */
enum class PresetLayout(val perPage: Int) { FOUR(4), SIX(6), EIGHT(8), SIDE(12), NONE(6) }

enum class Edges { NOTCH, HIDE_STATUS, FULL, SHOW_ALL }

/** How long the text of the station shows over other apps, in seconds. */
enum class Overlay(val seconds: Int) { OFF(0), SHORT(5), LONG(10), ALWAYS(Int.MAX_VALUE) }

/** What fills the picture when the station sends none. */
enum class Backdrop { NONE, BARS, CIRCLE, RAINBOW, EQUALISER, WAVES, RETRO, OWN }

enum class Daytime { SUN, DEVICE, NIGHT, DAWN, DAY, DUSK }

enum class Accent { AMBER, MINT, BLUE }

enum class Quality { LOW, MEDIUM, BEST }

/** What happens when the mobile data of the month reaches the limit. */
enum class AtLimit { GO_ON, LOW, STOP }

/** What a button on the steering wheel can do. */
enum class Job { NEXT, PREVIOUS, PAUSE, BACK, KEEP, OPEN }

/**
 * Everything the listener can set, and the few things Welle has to remember.
 * A property is saved as soon as it is set; [changes] then tells its name.
 */
class Prefs(private val store: Store) {
    interface Store {
        fun read(): Map<String, String>
        fun write(key: String, value: String?)
    }

    private val values = HashMap(store.read())

    /** Tells the name of the property, for example `Prefs::volume.name`. */
    val changes = Changes<String>()

    // General
    var language by choice(Language.AUTO)
    var startWithCar by flag(true)
    var showAtStart by flag(true)
    var homeKeepsPlaying by flag(true)
    var backCloses by flag(false)
    var closeForOthers by flag(true)
    var follow by flag(true)
    var online by flag(true)
    var steady by flag(false)
    var searchAtStart by flag(true)

    // Radio screen
    var presetLayout by choice(PresetLayout.SIX)
    var pages by number(3, 1..5)
    var stepAll by flag(false)
    var clock by flag(true)
    var details by flag(false)
    var textAbove by flag(false)
    var overlay by choice(Overlay.OFF)
    var edges by choice(Edges.NOTCH)

    // Picture
    var slideshow by flag(true)
    /** Percent of the picture behind that shines through the slideshow. */
    var seeThrough by number(0, PERCENT)
    var dimAtNight by flag(true)
    var nightBrightness by number(50, PERCENT)
    var backdrop by choice(Backdrop.BARS)
    /** Counts how often the listener chose an own picture, so that a new one shows at once. */
    var ownPicture by number(0)

    // Sound
    var volume by number(100, PERCENT)
    var evenVolume by flag(false)
    var lessNoise by flag(false)
    var muteForOthers by flag(false)
    var volumeForOthers by number(50, PERCENT)
    var traffic by flag(true)
    var trafficWhilePaused by flag(false)
    /** Minutes that stay in memory, 0 for none. */
    var goBack by number(10, 0..60)

    // Look
    var daytime by choice(Daytime.SUN)
    var accent by choice(Accent.AMBER)
    /** The theme in use; the look package knows what is in it. */
    var theme by text("horizon")

    // Steering wheel: the key code for each job, 0 for none. The media keys always work.
    var wheel by text("")
    var wheelSwapped by flag(false)

    // Web radio
    var searchService by text("https://de1.api.radio-browser.info")
    var quality by choice(Quality.MEDIUM)
    /** Megabytes a month after which Welle speaks up, 0 for never. */
    var dataLimit by number(1000)
    var atLimit by choice(AtLimit.LOW)
    var dataFromDay by number(1, 1..28)

    // Backup
    var backupToUsb by flag(false)

    // Remembered
    /** Settings were chosen that suit the device. */
    var fitted by flag(false)
    var lastStation by text("")

    /** Frequencies in kHz that had something to hear lately, the last one first. */
    var heardLately by text("")
    /** The listener paused the radio, so it stays silent at the next start. */
    var paused by flag(false)
    /** The questions after the first scan were answered. */
    var welcomed by flag(false)
    var lastBackup by text("")

    /** How many presets there are room for. */
    val slots get() = presetLayout.perPage * pages

    fun all(): Map<String, String> = HashMap(values)

    /** Takes over saved settings; what [saved] does not name goes back to the start. */
    fun replaceAll(saved: Map<String, String>) {
        for (key in values.keys - saved.keys) put(key, null)
        for ((key, value) in saved) put(key, value)
    }

    private fun put(key: String, value: String?) {
        if (values[key] == value) return
        if (value == null) values.remove(key) else values[key] = value
        store.write(key, value)
        changes.tell(key)
    }

    private fun flag(default: Boolean) = Pref(default, { it == "true" }, { it.toString() })

    /** Backups can be changed by hand, and nothing in Welle expects numbers that nobody can choose. */
    private fun number(default: Int, range: IntRange = 0..Int.MAX_VALUE) = Pref(default, { it.toIntOrNull()?.coerceIn(range) }, { it.toString() })
    private fun text(default: String) = Pref(default, { it }, { it })
    private inline fun <reified E : Enum<E>> choice(default: E) =
        Pref(default, { name -> enumValues<E>().find { it.name == name } }, { it.name })

    private inner class Pref<T>(
        private val default: T,
        private val parse: (String) -> T?,
        private val print: (T) -> String,
    ) : ReadWriteProperty<Prefs, T> {
        override fun getValue(thisRef: Prefs, property: KProperty<*>): T =
            values[property.name]?.let(parse) ?: default

        override fun setValue(thisRef: Prefs, property: KProperty<*>, value: T) =
            put(property.name, if (value == default) null else print(value))
    }

    private companion object {
        val PERCENT = 0..100
    }

    /** Keeps the settings only as long as the app runs, for tests and demos. */
    class Memory(private val start: Map<String, String> = emptyMap()) : Store {
        override fun read() = start
        override fun write(key: String, value: String?) = Unit
    }

    class Saved(private val file: SharedPreferences) : Store {
        override fun read() = file.all.mapValues { it.value.toString() }
        override fun write(key: String, value: String?) {
            file.edit().run { if (value == null) remove(key) else putString(key, value) }.apply()
        }
    }
}
