package me.ri3d.welle.system

import android.app.Activity
import android.os.Bundle

/**
 * Started by Android when the adapter gets power, which is a sign that the car was started. If the listener lets it start by
 * default, Welle may use the adapter without being asked. It shows nothing.
 */
class AdapterActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        ServiceLink.presence.carStarted(this)
        finish()
    }
}
