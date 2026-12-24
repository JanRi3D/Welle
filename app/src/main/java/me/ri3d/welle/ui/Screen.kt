package me.ri3d.welle.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.view.KeyEvent
import android.view.View
import me.ri3d.welle.Welle
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.look.Palette

/** Where one can be in the app. A place holds all that its screen needs to be built again, after a change of colours for example. */
sealed class Place {
    /** What a screen wants to find again when it is built anew, such as a text that was typed in. */
    var kept: Any? = null

    /**
     * The radio, or a message when there is nothing to play. [page] is the page of presets, -1 for the
     * one with the station that plays. [web]: the listener wants web radio, not the adapter.
     */
    class Radio(var page: Int = -1, var web: Boolean = false) : Place()
    class Stations(var group: Group = Group.ALL, var edit: Boolean = false, var words: String = "") : Place()
    class Scan : Place()

    /** The two questions after the first scan. */
    class StartCar(var unplug: Boolean = false) : Place()
    class Settings(var page: Page = Page.GENERAL) : Place()
    class Themes : Place()
    class Web(var tab: WebTab = WebTab.FIND) : Place()
    class SearchService : Place()
    class Privacy : Place()
    class Licences : Place()

    /** The file browser of old devices, see [Host.pickFile]. */
    class Files(val endings: List<String>, val picked: (PickedFile) -> Unit) : Place()
}

/** The groups on the station screen. An ensemble is only listed while the technical details are on. */
sealed class Group {
    object Presets : Group()
    object All : Group()
    object Dab : Group()
    class Ensemble(val id: Int) : Group()
    object Web : Group()
    object Songs : Group()

    companion object {
        val ALL: Group = All
    }
}

enum class Page { GENERAL, RADIO, WHEEL, PICTURE, SOUND, LOOK, LOGOS, WEB, BACKUP, ABOUT }

enum class WebTab { FIND, PLAYLIST, BY_HAND, MINE, DATA }

/** What a screen can ask of the activity it is in. */
interface Host {
    val activity: Activity
    val app: Welle

    /** The scale for all screens; one unit is 1/720 of the height. */
    val kit: Kit

    /** The pixels of the window that screens may use. */
    val width: Int
    val height: Int

    /** The colours right now. Settings use [Palette.SETTINGS] instead. */
    val palette: Palette

    fun go(place: Place)

    /** Opens a place instead of the one that shows, for tabs and pages next to each other. */
    fun swap(place: Place)
    fun back()

    /** Back to the radio, whatever was open. */
    fun radio()

    /** The Home button: the home screen of the device. The radio plays on or stops, as set. */
    fun home()

    fun show(sheet: Sheet)
    fun hideSheet()

    /** A short message at the bottom of the screen. */
    fun say(text: String)

    /** Lets the listener choose a file: in the picker of the system, or on old devices in Welle's own. An empty list allows all. */
    fun pickFile(endings: List<String>, picked: (PickedFile) -> Unit)

    /** Asks for a permission if it is not there yet. */
    fun allow(permission: String, done: (granted: Boolean) -> Unit)
}

/** Asks for what files in the public folders need: a permission on Android 6 to 9, nothing on other versions. */
fun Host.allowFiles(done: (granted: Boolean) -> Unit) =
    if (Build.VERSION.SDK_INT in 23..28) allow(Manifest.permission.WRITE_EXTERNAL_STORAGE, done) else done(true)

/** One screen. It lives until another place is opened, the colours change or the window gets another size. */
abstract class Screen(protected val host: Host) {
    protected val app get() = host.app
    protected open val kit get() = host.kit

    abstract val view: View

    /** The colours at the left and right end, for the strips beside the screen that a notch or a system bar takes. */
    open val sides: Pair<Int, Int> get() = host.palette.sky to host.palette.ground

    /** The screen can be seen: listen to what it shows. */
    open fun shown() = Unit

    /** Another app or screen covers it: stop listening and drawing. Always called before it goes away. */
    open fun hidden() = Unit

    /** The listener uses a knob or keys, and this screen just opened: something needs the focus. */
    open fun focus() {
        view.requestFocus()
    }

    /** True if the back button did something here, such as ending the editing of the presets. */
    open fun back(): Boolean = false

    /** A job of the steering wheel that this screen does itself. */
    open fun job(job: Job): Boolean = false

    /** Keys before they get their usual meaning. */
    open fun key(event: KeyEvent): Boolean = false
}
