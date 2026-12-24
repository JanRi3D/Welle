package me.ri3d.welle

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedDispatcher
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Language
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.PresetLayout
import me.ri3d.welle.data.SharedFile
import me.ri3d.welle.look.Palette
import me.ri3d.welle.radio.ScanPhase
import me.ri3d.welle.radio.Status
import me.ri3d.welle.screen.Shape
import me.ri3d.welle.screen.keepFocus
import me.ri3d.welle.screen.open
import me.ri3d.welle.system.ServiceLink
import me.ri3d.welle.system.perform
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Languages
import me.ri3d.welle.ui.Note
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Screen
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Stage
import me.ri3d.welle.ui.Stage.Companion.fillWith
import java.util.Locale
import kotlin.concurrent.thread

/** The only window of the app. It holds one screen at a time and knows the way back. */
class MainActivity : Activity(), Host {
    private lateinit var stage: Stage
    private var scene: Scene? = null
    private val places = ArrayList<Place>()
    private var screen: Screen? = null

    /** The screen while it can be seen. */
    private var awake: Screen? = null
    private var sheet: Sheet? = null

    /** What had the focus before the dialog. Only knobs and keyboards move a focus. */
    private var focusBefore: View? = null
    private var visible = false

    /** What a screen is built for. When any of it is different, the screen has to be built again. */
    private data class Frame(val palette: Palette, val width: Int, val height: Int, val language: Language, val locale: Locale)
    private var built: Frame? = null

    /** The screen that waits for a file from [Place.Files]. All others are built again on the way back. */
    private var asking: Screen? = null

    override val activity get() = this
    override val app: Welle get() = scene?.welle ?: (application as WelleApp).welle
    override lateinit var kit: Kit
    override var width = 0
    override var height = 0
    override val palette get() = app.looks.palette

    private val onColours: (Palette) -> Unit = { fit() }
    private val onSetting: (String) -> Unit = { name ->
        when (name) {
            Prefs::language.name -> fit()
            Prefs::edges.name -> stage.edges = app.prefs.edges
        }
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        if (application !is WelleApp) {
            // While Android saves its backup, the app runs without any of its parts. The next start is a real one.
            finish()
            return Process.killProcess(Process.myPid())
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stage = Stage(this, ::fit)
        setContentView(stage)
        stage.viewTreeObserver.addOnTouchModeChangeListener { isTouch -> if (!isTouch) startWithKeys() }
        if (Build.VERSION.SDK_INT >= 33) followBack()
        begin(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Demo.scene(this, intent) == null) return
        hideSheet()
        forget()
        begin(intent)
        if (visible) remember()
        built = null
        fit()
    }

    override fun onConfigurationChanged(now: Configuration) {
        super.onConfigurationChanged(now)
        fit()
    }

    /** Starts with the radio and a scan that is not over, or in debug builds with a scene of the design. */
    private fun begin(intent: Intent) {
        scene = Demo.scene(this, intent)
        places.clear()
        places += scene?.places ?: listOf(Place.Radio())
        if (scene == null && isScanning) places += Place.Scan()
        stage.edges = app.prefs.edges
    }

    private val isScanning get() = app.radio.state.scan.phase != ScanPhase.READY

    private fun remember() {
        app.looks.changes += onColours
        app.prefs.changes += onSetting
    }

    private fun forget() {
        app.looks.changes -= onColours
        app.prefs.changes -= onSetting
    }

    override fun onStart() {
        super.onStart()
        visible = true
        if (scene == null) ServiceLink.appVisible = true
        remember()
        app.radio.start()
        if (scene == null) playAgain()
        // Colours may have changed with the sun in the meantime.
        if (!fit()) wake(screen)
    }

    override fun onStop() {
        visible = false
        if (scene == null) ServiceLink.appVisible = false
        wake(null)
        forget()
        super.onStop()
    }

    /** Whoever opens the radio wants to hear it, unless they paused it. */
    private fun playAgain() {
        val state = app.radio.state
        // When the mobile data is used up, only the listener can decide to go on.
        val mayPlay = !app.prefs.paused && !isScanning && state.status != Status.DATA_USED_UP
        if (!state.on && mayPlay && state.station != null) app.radio.play()
    }

    override fun onWindowFocusChanged(focused: Boolean) {
        super.onWindowFocusChanged(focused)
        if (focused) stage.apply()
    }

    // The screen

    /** Builds the screen again if it does not fit any more. A window that cannot be seen waits until it can. */
    private fun fit(): Boolean {
        if (!visible || stage.innerWidth <= 0 || stage.innerHeight <= 0) return false
        @Suppress("DEPRECATION")
        val now = Frame(palette, stage.innerWidth, stage.innerHeight, app.prefs.language, resources.configuration.locale)
        val old = built
        if (now == old) return false
        // A dialog is made for the scale it was opened with.
        if (old != null && (old.width != now.width || old.height != now.height)) hideSheet()
        built = now
        width = now.width
        height = now.height
        kit = Kit(this, Shape.scale(width, height, 720f, 1150f), Languages.texts(this, now.language), app.logos)
        suit()
        asking = null
        if (old == null) openTop() else openAgain()
        if (isFileLost) say(kit.text(R.string.app_choose_again))
        isFileLost = false
        scene?.ready(this)
        return true
    }

    /** The first start: some settings depend on the device. */
    private fun suit() {
        val prefs = app.prefs
        if (prefs.fitted) return
        prefs.fitted = true
        if (Shape.of(width, height) != Shape.WIDE) prefs.presetLayout = PresetLayout.FOUR
        if (isHandheld()) prefs.startWithCar = false
    }

    /** Phones are made to be held upright, and nobody expects music from them after they were switched on. */
    @Suppress("DEPRECATION")
    private fun isHandheld(): Boolean {
        val display = windowManager.defaultDisplay
        val size = Point().also(display::getSize)
        val isTurned = display.rotation == Surface.ROTATION_90 || display.rotation == Surface.ROTATION_270
        return size.x < size.y != isTurned
    }

    /** Shows the last of the [places], in a new screen unless there is [one] for it already. */
    private fun openTop(one: Screen? = null) {
        hideKeyboard()
        wake(null)
        val next = one ?: open(places.last(), this)
        screen = next
        stage.content.removeAllViews()
        stage.content.fillWith(next.view)
        stage.sides = next.sides
        if (visible) wake(next)
        if (!stage.isInTouchMode) next.focus()
    }

    /** The new screen looks much like the old one, so it stays where that was scrolled to, and a knob on its button. */
    private fun openAgain() {
        val before = scrolls(stage.content).map { it.scrollY }
        keepFocus { openTop() }
        scrolls(stage.content).zip(before) { scroll, y -> scroll.post { if (scroll.scrollY == 0) scroll.scrollTo(0, y) } }
    }

    private fun scrolls(view: View): List<Scroll> = when (view) {
        is Scroll -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { scrolls(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun wake(next: Screen?) {
        awake?.hidden()
        awake = next
        next?.shown()
    }

    override fun go(place: Place) {
        places += place
        openTop()
    }

    override fun swap(place: Place) {
        // Whoever goes on to another page of the settings leaves what was opened from the last one, too.
        val first = places.indexOfFirst(::isSetting)
        if (first >= 0 && isSetting(place)) while (places.lastIndex > first) places.removeAt(places.lastIndex)
        places[places.lastIndex] = place
        openTop()
    }

    private fun isSetting(place: Place) = place is Place.Settings || place is Place.Web

    override fun radio() {
        hideSheet()
        while (places.size > 1) places.removeAt(places.lastIndex)
        openTop()
    }

    override fun back() {
        when {
            sheet != null -> hideSheet()
            screen?.back() == true -> Unit
            places.size > 1 -> {
                val left = places.removeAt(places.lastIndex)
                openTop(if (left is Place.Files) asking else null)
                asking = null
            }
            app.prefs.backCloses -> {
                app.radio.close()
                finish()
            }
            else -> moveTaskToBack(true)
        }
    }

    override fun home() {
        // A scan takes a while, and the listener may do something else in the meantime.
        if (!app.prefs.homeKeepsPlaying && app.radio.state.scan.phase != ScanPhase.RUNNING) app.radio.close()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(home)
        } catch (e: ActivityNotFoundException) {
            moveTaskToBack(true)
        }
    }

    override fun show(sheet: Sheet) {
        hideSheet()
        focusBefore = currentFocus
        stage.covered = true
        hideKeyboard()
        this.sheet = sheet
        stage.cover.fillWith(sheet)
        sheet.dismiss = ::hideSheet
        if (!stage.isInTouchMode) sheet.requestFocus()
    }

    override fun hideSheet() {
        val old = sheet ?: return
        sheet = null
        stage.cover.removeView(old)
        stage.covered = false
        if (!stage.isInTouchMode) focusBefore?.requestFocus()
        focusBefore = null
        old.closed()
    }

    override fun say(text: String) = Note.show(stage.cover, kit, text)

    private fun hideKeyboard() {
        val focused = currentFocus ?: return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }

    // Keys

    /** For the back button and, before Android 13, for gestures. Later ones come by [followBack]. */
    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = back()

    @TargetApi(33)
    private fun followBack() = onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }

    /** The key that comes now has shown where the focus is, and that is all it does. */
    private var isSpent = false

    /** The first turn of a knob after a touch. Android would start at the top left, not at the most important button. */
    private fun startWithKeys() {
        if (currentFocus != null) return
        sheet?.requestFocus() ?: screen?.focus()
        isSpent = currentFocus != null
        stage.post { isSpent = false }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val asked = sheet
        if (asked?.keys?.invoke(event) == true) return true
        if (asked == null && screen?.key(event) == true) return true
        val job = app.wheel.jobOf(event) ?: return isSpent || super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && screen?.job(job) != true) {
            if (job == Job.OPEN) radio() else app.perform(job, event.keyCode)
        }
        return true
    }

    // Files and permissions

    private var picked: ((PickedFile) -> Unit)? = null
    private var allowed: ((Boolean) -> Unit)? = null

    /** The listener has chosen a file, but in the meantime Android has ended the app that wanted it. */
    private var isFileLost = false

    override fun pickFile(endings: List<String>, picked: (PickedFile) -> Unit) {
        val asker = screen
        val answer = { file: PickedFile ->
            picked(file)
            // The colours changed while the listener was choosing: the answer went to a screen that is gone.
            if (screen !== asker) openTop()
        }
        if (Build.VERSION.SDK_INT < 19) return browse(endings, answer)
        this.picked = answer
        // The endings of playlists, themes and logo packs have no type that every file app knows.
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, PICK)
        } catch (e: ActivityNotFoundException) {
            // Many car radios come without the file picker of Android.
            browse(endings, answer)
        }
    }

    private fun browse(endings: List<String>, picked: (PickedFile) -> Unit) = allow(Manifest.permission.READ_EXTERNAL_STORAGE) { granted ->
        if (granted) {
            asking = screen
            go(Place.Files(endings, picked))
        } else {
            say(kit.text(R.string.app_no_files))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data
        val picked = picked
        this.picked = null
        if (request != PICK || result != RESULT_OK || uri == null) return
        if (picked == null) {
            isFileLost = true
            return
        }
        // An app that keeps its files on the internet takes its time to say what they are called.
        thread {
            val file = SharedFile(contentResolver, uri, nameOf(uri))
            runOnUiThread { picked(file) }
        }
    }

    /** What the app that hands out a file calls it. */
    private fun nameOf(address: Uri): String {
        val name = try {
            contentResolver.query(address, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.run {
                try {
                    if (moveToFirst()) getString(0) else null
                } finally {
                    close()
                }
            }
        } catch (e: RuntimeException) {
            null // Not every app that has files can say what they are called.
        }
        return name ?: address.lastPathSegment.orEmpty()
    }

    override fun allow(permission: String, done: (Boolean) -> Unit) {
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return done(true)
        allowed = done
        requestPermissions(arrayOf(permission), ALLOW)
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, results: IntArray) {
        val done = allowed ?: return
        allowed = null
        // The colours may follow the sun of this place now.
        (application as WelleApp).permissionsChanged()
        done(results.firstOrNull() == PackageManager.PERMISSION_GRANTED)
    }

    private companion object {
        const val PICK = 1
        const val ALLOW = 2
    }
}
