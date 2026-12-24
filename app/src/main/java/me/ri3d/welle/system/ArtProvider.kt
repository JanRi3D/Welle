package me.ri3d.welle.system

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import me.ri3d.welle.Welle
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The pictures for the launcher: /slide is the one the station sends, /logo/ with the id of a station its logo. Only for reading. */
class ArtProvider : ContentProvider() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = if (uri.pathSegments.firstOrNull() in listOf(SLIDE, LOGO)) "image/*" else null

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val path = uri.pathSegments
        if (mode != "r") throw FileNotFoundException("Only for reading: $uri")
        return when {
            path.size == 1 && path[0] == SLIDE -> slide() ?: throw FileNotFoundException("No slide")
            path.size == 2 && path[0] == LOGO -> logo(path[1]) ?: throw FileNotFoundException("No logo of ${path[1]}")
            else -> throw FileNotFoundException("Nothing here: $uri")
        }
    }

    private fun slide(): ParcelFileDescriptor? {
        val slide = ask { it.radio.state.slide } ?: return null
        return file { it.write(slide.data) }
    }

    private fun logo(id: String): ParcelFileDescriptor? {
        if (ask { it.logos.has(id) } != true) return null
        // As long as it is only on the disk there is nothing to get, but to ask for it has it read.
        repeat(TRIES) {
            val logo = ask { welle -> welle.library[id]?.let { welle.logos[it] } }
            if (logo != null) return file { logo.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Thread.sleep(TRY_AGAIN_MS)
        }
        return null
    }

    /**
     * Gets something from the main thread, where the radio lives. Others may ask before the application is ready, which it is
     * as soon as the main thread has time.
     */
    private fun <T> ask(question: (Welle) -> T?): T? {
        val answer = FutureTask { question(ServiceLink.presence.welle) }
        if (Looper.myLooper() == Looper.getMainLooper()) answer.run() else main.post(answer)
        return try {
            answer.get(PATIENCE_MS, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            null
        }
    }

    /** A file that is gone as soon as nobody reads it any more. */
    private fun file(write: (OutputStream) -> Unit): ParcelFileDescriptor {
        try {
            val file = File.createTempFile("art", null, context!!.cacheDir)
            try {
                file.outputStream().use(write)
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } finally {
                file.delete()
            }
        } catch (e: IOException) {
            throw FileNotFoundException("No room for a picture: $e")
        }
    }

    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0

    internal companion object {
        private const val SLIDE = "slide"
        private const val LOGO = "logo"
        private const val PATIENCE_MS = 3_000L
        private const val TRIES = 20
        private const val TRY_AGAIN_MS = 100L

        fun slide(context: Context): Uri = base(context).appendPath(SLIDE).build()
        fun logo(context: Context, id: String): Uri = base(context).appendPath(LOGO).appendPath(id).build()

        private fun base(context: Context) = Uri.Builder().scheme("content").authority(context.packageName + ".art")
    }
}
