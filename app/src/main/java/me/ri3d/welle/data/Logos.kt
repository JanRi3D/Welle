package me.ri3d.welle.data

import android.graphics.Bitmap

enum class LogoNote { NONE, WAITING, SET, NOT_FOUND }

/** The download of all logos. [notes] has an entry for each station it looked at or will look at. */
data class LogoLoad(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val logos: Int = 0,
    val notes: Map<String, LogoNote> = emptyMap(),
)

/** The logos of the stations: small square pictures without transparent parts, one file for each. For the main thread. */
interface Logos {
    /** Tells the id of a station whose logo came, changed or went. */
    val changes: Changes<String>

    /** The logo if it is in memory. If it is only on disk it is loaded, and [changes] tells when it is there. */
    operator fun get(station: Station): Bitmap?

    fun has(id: String): Boolean

    /** Takes a picture as the logo. Not [ok][done] if the file is no picture. */
    fun set(id: String, picture: PickedFile, done: (ok: Boolean) -> Unit)
    fun remove(id: String)

    val load: LogoLoad
    val loadChanges: Changes<LogoLoad>

    /** Looks for the logos of all stations: DAB from the broadcasters, web radio from the station list. */
    fun download()
    fun stopDownload()

    /** Takes the logos from a saved set and tells how many fit a station here, or null if the file is none. */
    fun openPack(file: PickedFile, done: (count: Int?) -> Unit)

    /** Saves all logos as a set in the Documents folder and tells its name. */
    fun savePack(done: (name: String?) -> Unit)
}
