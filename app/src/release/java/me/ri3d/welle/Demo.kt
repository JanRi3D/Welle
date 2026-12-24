package me.ri3d.welle

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.data.Loop

/** The app for listeners has no scenes and only real adapters. */
@Suppress("UNUSED_PARAMETER")
object Demo {
    fun scene(activity: Activity, intent: Intent): Scene? = null
    fun watch(app: Application) = Unit
    fun tuner(context: Context, loop: Loop): Tuner? = null
}
