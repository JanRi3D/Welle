package me.ri3d.welle.system

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import me.ri3d.welle.data.Language
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.ui.Languages

/**
 * The texts in the language of the listener, for whatever is no screen. They are read every second, and opening them takes
 * long, so that happens only when the language or the device has changed.
 */
internal class Texts(private val context: Context, private val prefs: Prefs) {
    private var language: Language? = null
    private var device: Configuration? = null
    private lateinit var texts: Resources

    fun get(): Resources {
        val device = context.resources.configuration
        if (language != prefs.language || this.device != device) {
            language = prefs.language
            this.device = Configuration(device)
            texts = Languages.texts(context, prefs.language)
        }
        return texts
    }
}
