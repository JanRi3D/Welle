package me.ri3d.welle.system

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import me.ri3d.welle.R
import me.ri3d.welle.Welle
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.radio.RadioState

/** What the rest of Android sees of the radio, and what it wants from it. */
internal class Presence(val welle: Welle, private val wheel: KeyWheel, loop: Loop) : MediaControls.Listener {
    private val context = welle.context
    private val radio = welle.radio
    private val prefs = welle.prefs
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val notifications = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val notes = context.getSharedPreferences("welle2-service", Context.MODE_PRIVATE)
    private val texts = Texts(context, prefs)

    private val timer = SleepTimer(loop, leave = ::leave)
    private val carStart = CarStart(prefs, loop)
    private val overlay = Overlay(welle, loop)
    private val controls = MediaControls.of(context, loop, this)
    private val card = PlayerCard(context, controls)
    private val refresh = Seldom(loop, 500, ::refreshNow)
    private val cover = Cover(welle) { refresh() }
    private val limit = LimitWatch(prefs, welle.meter, ::maySpeak) {
        Toast.makeText(context, texts.get().getText(R.string.system_limit), Toast.LENGTH_LONG).show()
    }
    private var shown: Pair<OnAir, Bitmap?>? = null

    private var service: RadioService? = null

    /** The service was asked for and is not there yet, or Android does not allow it. */
    private var isCalled = false

    /** The last button that reached every app was for another one. So are the next ones, until the radio is heard again. */
    private var othersTurn = false

    /** The radio was on when Welle ended last. */
    private val wasOn = notes.getBoolean(ON, false)
    private var isOn = false

    /** Welle is on the screen. */
    var visible = false
        set(value) {
            if (field == value) return
            field = value
            overlay.appVisible = value
            // What Android did not allow in the background it allows now.
            if (value) isCalled = false
            limit.look()
            look()
        }

    init {
        wheel.work = ::pressed
        Plug(context, carStart::unplugged)
        // Whoever pulls the headphones out of a phone wants silence. In a car the loudspeaker goes off with the engine.
        Headphones(context) { if (prefs.startWithCar) hush() else if (radio.state.plays) radio.pause() }
        radio.changes += { look() }
        prefs.changes += { name ->
            when (name) {
                Prefs::traffic.name, Prefs::trafficWhilePaused.name -> look()
                Prefs::slideshow.name, Prefs::language.name -> {
                    cover.look(radio.state)
                    refresh()
                }
            }
        }
        look()
    }

    private fun look() {
        val state = radio.state
        if (state.on != isOn) onOrOff(state)
        if (state.isHeard) othersTurn = false
        carStart.look(state, visible)
        timer.look(state, visible, prefs.traffic && prefs.trafficWhilePaused)
        if (!state.isActive) isCalled = false else if (service == null && !isCalled) call()
        wheel.hears = timer.isInUse || visible || controls.isShown == true
        if (!timer.isInUse) return
        cover.look(state)
        refresh()
    }

    private fun onOrOff(state: RadioState) {
        isOn = state.on
        notes.edit().putBoolean(ON, isOn).apply()
        if (isOn) controls.begin()
    }

    /** Pauses the radio although the listener has not done so. The next time Welle is opened, it plays. */
    private fun hush() {
        if (!radio.state.plays) return
        val wasPaused = prefs.paused
        radio.pause()
        prefs.paused = wasPaused
    }

    // What others see

    /** Android shows a short message of an app without the right to notifications only while that app is on the screen. */
    private fun maySpeak() = visible || Build.VERSION.SDK_INT < 24 || notifications.areNotificationsEnabled()

    /** The notification for the service. */
    fun card(): Notification = card.draw(OnAir.of(radio.state, texts.get()), cover.picture, texts.get())

    private fun refreshNow() {
        if (!timer.isInUse) return
        val now = OnAir.of(radio.state, texts.get()) to cover.picture
        if (now == shown) return
        shown = now
        controls.show(now.first, now.second)
        if (service != null) card.show(card())
    }

    // The service

    /** Has Android start the service. False if it does not allow that. */
    private fun call(intent: Intent = Intent(context, RadioService::class.java)): Boolean {
        isCalled = true
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
            return true
        } catch (e: IllegalStateException) {
            // From Android 12 on, when Welle was not on the screen and nobody pressed anything.
            Log.w("Welle", "The radio may not start now: $e")
            return false
        }
    }

    /** The service is there. Without an [intent], Android has brought it back after it had to end Welle. */
    fun arrived(service: RadioService, intent: Intent?) {
        this.service = service
        isCalled = false
        val order = if (intent != null) Order.of(intent) else Order.PLAY.takeIf { mayGoOn }
        order?.let(::follow)
        // The order may have come to nothing. Then the service is not needed.
        timer.startOver()
        look()
    }

    /** The radio is not in use any more. While Welle is on the screen it stays [ready] all the same. */
    private fun leave(ready: Boolean) {
        controls.end()
        shown = null
        service?.leave()
        service = null
        if (!ready) radio.close()
    }

    /** The service has ended. If nobody here wanted that, someone stopped Welle in the settings of Android. */
    fun lost(service: RadioService) {
        if (this.service !== service) return
        this.service = null
        radio.close()
    }

    // Orders

    private fun follow(order: Order) {
        if (order != Order.PAUSE && order != Order.AUTOSTART) radio.start()
        when (order) {
            Order.TOGGLE -> radio.toggle()
            Order.NEXT -> radio.next()
            Order.PREV -> radio.previous()
            Order.PLAY -> radio.play()
            Order.PAUSE -> radio.pause()
            Order.AUTOSTART -> carStarted(context)
        }
    }

    /** The radio was on when Welle ended, and nobody has paused it since. */
    private val mayGoOn get() = wasOn && !prefs.paused

    // Buttons

    override fun mediaButton(event: KeyEvent) = mediaButton(event, Way.MEDIA_BUTTON)
    fun mediaButton(event: KeyEvent, way: Way) = wheel.mediaButton(event, way)

    override fun pressed(job: Job, key: Int) {
        pressed(job, key, Way.MEDIA_BUTTON)
    }

    /** A button that no window of Welle saw. False if it is not meant for the radio. */
    private fun pressed(job: Job, key: Int, way: Way): Boolean {
        // The other ways lead to every app. There the launcher shows for whom a button is.
        val isShown = if (way == Way.MEDIA_BUTTON) null else controls.isShown
        val inUse = timer.isInUse || visible || isShown == true
        val wantsSound = wheel.wantsSound(key)
        val othersPlay = audio.isMusicActive || way != Way.MEDIA_BUTTON && (othersTurn || isShown == false)
        if (!isMeant(job, wantsSound, way, radio.state.isHeard, inUse, othersPlay)) {
            othersTurn = othersPlay
            return false
        }
        // Newer versions of Android give the sound only to a radio whose service is in the foreground, and take it out of
        // there during a long pause. A button may bring it back.
        val order = if (radio.state.plays) null else orderFor(job, wantsSound)
        if (order != null && (call(order.intent(context)) || !inUse)) return true
        // This way other apps ask for silence when they need the sound.
        if (job == Job.PAUSE && wantsSound == false && way.isBroadcast) hush() else welle.perform(job, key)
        return true
    }

    /** What makes a silent radio play, if the job is one of those that do. */
    private fun orderFor(job: Job, wantsSound: Boolean?) = when (job) {
        Job.NEXT -> Order.NEXT
        Job.PREVIOUS -> Order.PREV
        Job.PAUSE -> Order.PLAY.takeIf { wantsSound != false }
        Job.BACK, Job.KEEP, Job.OPEN -> null
    }

    // The start of the car

    /** The car may have been started. [byBoot]: that is not known from the adapter, but because Android has started. */
    fun carStarted(from: Context, byBoot: Boolean = false) {
        val plan = carStart.plan(radio.state.on, timer.isInUse, visible)
        if (plan.search) radio.search()
        // From Android 15 on the sound may not begin with the start of Android. Welle on the screen plays by itself.
        if (plan.play && !(byBoot && Build.VERSION.SDK_INT >= 35)) {
            if (service != null) follow(Order.PLAY) else call(Order.PLAY.intent(context))
        }
        if (plan.show) from.showWelle()
    }

    /** Another version of Welle was installed. That has ended the one that ran. */
    fun updated() {
        if (mayGoOn) call(Order.PLAY.intent(context))
    }

    private companion object {
        const val ON = "on"
    }
}
