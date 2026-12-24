package me.ri3d.welle.ui

import android.annotation.TargetApi
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import me.ri3d.welle.data.Language
import java.util.Locale

/** The texts in the language the listener chose, whatever the language of the device is. */
object Languages {
    @Suppress("DEPRECATION")
    fun texts(context: Context, language: Language): Resources {
        val wanted = Configuration(context.resources.configuration)
        wanted.locale = when (language) {
            Language.AUTO -> spoken(if (Build.VERSION.SDK_INT >= 24) all(wanted) else listOf(wanted.locale))
            Language.ENGLISH -> Locale.ENGLISH
            Language.GERMAN -> Locale.GERMAN
        }
        return if (Build.VERSION.SDK_INT >= 17) separate(context, wanted) else shared(context, wanted)
    }

    /** The first language of the device that Welle speaks. Names of months and numbers follow it, too. */
    internal fun spoken(languages: List<Locale>) =
        languages.firstOrNull { it.language == Locale.ENGLISH.language || it.language == Locale.GERMAN.language } ?: Locale.ENGLISH

    @TargetApi(24)
    private fun all(configuration: Configuration) = configuration.locales.run { List(size()) { get(it) } }

    @TargetApi(17)
    private fun separate(context: Context, wanted: Configuration) = context.createConfigurationContext(wanted).resources

    /** On Android 4.1 this changes the language of all resources of the app, so it is needed for the way back as well. */
    @Suppress("DEPRECATION")
    private fun shared(context: Context, wanted: Configuration) = Resources(context.assets, context.resources.displayMetrics, wanted)
}
