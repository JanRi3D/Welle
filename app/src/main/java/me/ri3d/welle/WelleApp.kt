package me.ri3d.welle

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import me.ri3d.welle.audio.TapePlayer
import me.ri3d.welle.dab.UsbTuner
import me.ri3d.welle.data.FileBackups
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.data.OldStations
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.SharedStorage
import me.ri3d.welle.logo.LogoStore
import me.ri3d.welle.look.SkyLooks
import me.ri3d.welle.net.Dns
import me.ri3d.welle.net.MonthMeter
import me.ri3d.welle.net.NetHttp
import me.ri3d.welle.net.NetStream
import me.ri3d.welle.net.RadioBrowser
import me.ri3d.welle.net.RadioDns
import me.ri3d.welle.radio.Allowance
import me.ri3d.welle.radio.Engine
import me.ri3d.welle.system.KeyWheel
import me.ri3d.welle.system.NetworkWatch
import me.ri3d.welle.system.ServiceLink
import me.ri3d.welle.system.SystemFocus
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** Puts the parts of the radio together. */
class WelleApp : Application() {
    lateinit var welle: Welle
        private set
    private lateinit var looks: SkyLooks
    private lateinit var meter: MonthMeter

    override fun onCreate() {
        super.onCreate()
        val loop = MainLoop()
        val now = System::currentTimeMillis
        val prefs = Prefs(Prefs.Saved(getSharedPreferences("welle2", MODE_PRIVATE)))
        val library = library()

        val storage = SharedStorage(this, loop)
        val themes = File(filesDir, "themes")
        val logoFolder = File(filesDir, "logos")
        val ownPicture = File(filesDir, "picture")
        // Before anything reads these files: it puts them right if a restore was cut short.
        val backups = FileBackups(this, library, prefs, themes, logoFolder, ownPicture, storage, loop, now)
        looks = SkyLooks(this, prefs, themes, storage, loop, now)
        meter = MonthMeter(prefs, getSharedPreferences("welle2-data", MODE_PRIVATE), now)

        val http = NetHttp(this)
        val dns = Dns(this)
        val radioDns = RadioDns(http, dns, loop, File(cacheDir, "radiodns"), { Allowance(prefs, meter).quality })
        val logos = LogoStore(logoFolder, library, radioDns, http, storage, loop)
        backups.restored += {
            looks.reload()
            logos.reload()
        }

        val radio = Engine(
            prefs, library, Demo.tuner(this, loop) ?: UsbTuner(this, loop), TapePlayer(this, loop), NetStream(http, loop), radioDns,
            SystemFocus(this, loop), meter, loop,
        )
        var wasOn = false
        radio.changes += { state ->
            if (wasOn && !state.on) meter.flush()
            wasOn = state.on
        }
        NetworkWatch(this, radio::networkCame)
        val wheel = KeyWheel(this, prefs, loop)
        val search = RadioBrowser(http, dns, prefs, loop, { NetStream(http, loop) }, { meter.add(it, forDab = false) })
        welle = Welle(this, prefs, library, logos, looks, radio, search, meter, wheel, backups, storage, ownPicture, now)
        ServiceLink.follow(welle, wheel, loop)
        // Only now, because building the parts reads from the disk once, and that is how it should be.
        Demo.watch(this)
    }

    /** The stations and presets. The first start after an update takes them over from Welle 1. */
    private fun library(): Library {
        val disk = Executors.newSingleThreadExecutor()
        val file = File(filesDir, "library.json")
        val library = Library(file) { write -> disk.execute { quietly("save the stations", write) } }
        quietly("read the stations", library::load)
        if (!file.isFile) quietly("take over the old stations") {
            val old = File(filesDir, "stations.json")
            if (old.isFile) OldStations.read(old.readText())?.let(library::read)
        }
        return library
    }

    /** A full or broken disk is no reason to end the music. */
    private fun quietly(what: String, work: () -> Unit) = try {
        work()
    } catch (e: IOException) {
        Log.w("Welle", "Cannot $what: $e")
        Unit
    }

    /** The listener answered whether Welle may use something. The colours can go by the position now, or no longer. */
    fun permissionsChanged() = looks.configurationChanged()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) meter.flush()
    }
}
