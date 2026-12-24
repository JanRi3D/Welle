package me.ri3d.welle

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import android.view.ViewGroup
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.data.Loop
import me.ri3d.welle.demo.Remote
import me.ri3d.welle.demo.Shot
import me.ri3d.welle.demo.SimTuner
import me.ri3d.welle.demo.Tour
import me.ri3d.welle.demo.World
import me.ri3d.welle.demo.carBoards
import me.ri3d.welle.demo.lookBoards
import me.ri3d.welle.demo.radioBoards
import me.ri3d.welle.demo.scanBoards
import me.ri3d.welle.demo.pageBoards
import me.ri3d.welle.demo.stationBoards
import me.ri3d.welle.demo.webBoards
import me.ri3d.welle.ui.Host

/**
 * Shows any artboard of the design, by its name, to compare the two:
 *
 *     adb shell am start -n me.ri3d.welle/.MainActivity --es board Main
 *
 * "--es size 800x480" uses only that part of the screen, "--es language GERMAN" and other settings
 * go into the prefs under their name.
 */
object Demo {
    private val boards = radioBoards + stationBoards + scanBoards + pageBoards + webBoards + lookBoards + carBoards

    fun scene(activity: Activity, intent: Intent): Scene? {
        intent.getStringExtra("tour")?.let { sizes ->
            Tour(activity, intent.getStringExtra("only")?.split(',') ?: boards.keys.toList(), sizes.split(',')).go()
        }
        val board = boards[intent.getStringExtra("board") ?: return null] ?: return null
        val world = World(activity.applicationContext)
        val extras = intent.extras?.keySet().orEmpty() - setOf("board", "size")
        val shot = world.board()
        world.prefs.replaceAll(world.prefs.all() + extras.associateWith { intent.getStringExtra(it).orEmpty() })
        val size = (intent.getStringExtra("size") ?: shot.size).split('x').mapNotNull(String::toIntOrNull)
        return DemoScene(world.welle, shot, size)
    }

    /**
     * Lets the computer look at the screen, see [Remote], and writes to the log when the main thread waits for a disk or the
     * network, and when something is never closed.
     */
    fun watch(app: Application) {
        Remote(app)
        // Android 4 sets a policy of its own when the app has been created.
        Handler(Looper.getMainLooper()).post {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build())
        }
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectActivityLeaks().detectLeakedRegistrationObjects().penaltyLog().build())
    }

    /** A simulated adapter, if the computer asked for one. */
    fun tuner(context: Context, loop: Loop): Tuner? = SimTuner.wanted(context, loop)

    private class DemoScene(override val welle: Welle, private val shot: Shot, private val size: List<Int>) : Scene {
        override val places = shot.places
        private var done = false

        override fun ready(host: Host) {
            val stage = host.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            val (w, h) = size.takeIf { it.size == 2 } ?: listOf(-1, -1)
            if (stage.layoutParams.width != w || stage.layoutParams.height != h) {
                stage.layoutParams = stage.layoutParams.apply {
                    width = w
                    height = h
                }
                if (size.size == 2) return
            }
            if (done) return
            done = true
            shot.then(host)
        }
    }
}
