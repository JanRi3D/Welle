package me.ri3d.welle.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import me.ri3d.welle.Welle
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Prefs

/** Tells the launcher OpenDashboard what is on, in a broadcast that stays, so that it also learns it when it starts later. */
internal class Dashboard(private val welle: Welle, loop: Loop) {
    private val context = welle.context
    private val texts = Texts(context, welle.prefs)
    private var sent: DashboardState? = null

    // The version begins where no earlier run of Welle can have been, because the launcher keeps pictures by it.
    private var artVersion = System.currentTimeMillis()
    private var art = ""
    private var slide: Slide? = null

    private val tell = Seldom(loop, 500, ::tellNow)

    fun start() {
        welle.radio.changes += { tell() }
        welle.library.changes += { tell() }
        welle.logos.changes += { id ->
            if (id == (welle.radio.state.traffic ?: welle.radio.state.station)?.id) artVersion++
            tell()
        }
        welle.prefs.changes += { name -> if (name in SETTINGS) tell() }
        tell()
    }

    private fun tellNow() {
        val state = welle.radio.state
        look()
        val status = state.words()?.read(texts.get()).orEmpty()
        val now = DashboardState.of(state, welle.library, welle.prefs.stepAll, status, art, artVersion)
        if (now == sent) return
        sent = now
        broadcast(now)
    }

    /** Which picture belongs to it. */
    private fun look() {
        val state = welle.radio.state
        val station = state.traffic ?: state.station
        val slide = state.slide.takeIf { welle.prefs.slideshow && state.traffic == null }
        val now = when {
            slide != null -> ArtProvider.slide(context)
            station != null && welle.logos.has(station.id) -> ArtProvider.logo(context, station.id)
            else -> Uri.EMPTY
        }.toString()
        if (now != art || slide != this.slide) artVersion++
        art = now
        this.slide = slide
    }

    @Suppress("DEPRECATION")
    private fun broadcast(state: DashboardState) {
        val intent = Intent(ACTION)
            .putExtra("source", state.source)
            .putExtra("station", state.station)
            .putExtra("text", state.text)
            .putExtra("status", state.status)
            .putExtra("playing", state.playing)
            .putExtra("state", state.state)
            .putExtra("index", state.index)
            .putExtra("count", state.count)
            .putExtra("preset", state.preset)
            .putExtra("art", state.art)
            .putExtra("artVersion", state.artVersion)
        try {
            context.sendStickyBroadcast(intent)
        } catch (e: RuntimeException) {
            Log.w("Welle", "The launcher does not get to know what is on: $e")
        }
    }

    private companion object {
        const val ACTION = "me.ri3d.welle.STATE"
        val SETTINGS = setOf(Prefs::language.name, Prefs::stepAll.name, Prefs::slideshow.name)
    }
}
