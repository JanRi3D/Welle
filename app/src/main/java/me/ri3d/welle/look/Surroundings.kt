package me.ri3d.welle.look

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.Location
import android.location.LocationManager
import me.ri3d.welle.data.textOf
import java.util.TimeZone

/** What the colours have to know about the device. */
internal interface Surroundings {
    /** The night mode of the system is on. */
    val isDark: Boolean
    val zone: TimeZone

    /** The last position the device knows, or null. */
    fun position(): Position?

    /** The theme files that come with the app. */
    fun themes(): List<String>

    /** [changed] is called when the clock was set, the time zone or the night mode changed, or the device woke up. */
    fun watch(changed: () -> Unit)
}

/** The device as it is. */
internal class Device(context: Context) : Surroundings {
    private val context = context.applicationContext

    override val isDark
        get() = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    override val zone: TimeZone get() = TimeZone.getDefault()

    /** Only looks up what others found out; it never asks for a new position. */
    @SuppressLint("MissingPermission")
    override fun position(): Position? {
        if (!isAllowed(ACCESS_COARSE_LOCATION) && !isAllowed(ACCESS_FINE_LOCATION)) return null
        val service = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val known = listOf(LocationManager.PASSIVE_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).mapNotNull {
            try {
                service.getLastKnownLocation(it)
            } catch (e: RuntimeException) {
                null // The device has no such provider, or wants the finer permission for it.
            }
        }
        return known.filter(::isReal).maxByOrNull { it.time }?.let { Position(it.latitude, it.longitude) }
    }

    /** Receivers without a signal like to say that they are at zero degrees, or no number at all. */
    private fun isReal(place: Location) =
        place.latitude in -90.0..90.0 && place.longitude in -180.0..180.0 && (place.latitude != 0.0 || place.longitude != 0.0)

    private fun isAllowed(permission: String) = context.checkCallingOrSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    override fun themes(): List<String> = context.assets.list("themes").orEmpty().map { name ->
        context.assets.open("themes/$name").use { textOf(it.readBytes()) }
    }

    override fun watch(changed: () -> Unit) {
        val events = IntentFilter(Intent.ACTION_TIME_CHANGED)
        events.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        events.addAction(Intent.ACTION_SCREEN_ON) // Timers stand still while the device sleeps.
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = changed()
        }, events)
        context.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(configuration: Configuration) = changed()

            @Suppress("OVERRIDE_DEPRECATION")
            override fun onLowMemory() = Unit
        })
    }
}
