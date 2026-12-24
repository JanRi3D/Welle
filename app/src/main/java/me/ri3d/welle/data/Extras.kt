package me.ri3d.welle.data

import android.content.Intent
import android.os.Parcelable

/**
 * What an intent brings with it as [name]. Any app may send one, so it can also be something else, or of a class that
 * only the sender knows. Then this is null.
 */
@Suppress("DEPRECATION")
internal inline fun <reified T : Parcelable> Intent.parcel(name: String): T? = try {
    getParcelableExtra<Parcelable>(name) as? T
} catch (e: RuntimeException) {
    null
}
