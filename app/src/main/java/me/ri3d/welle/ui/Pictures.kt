package me.ri3d.welle.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/** Reads pictures away from the main thread, one at a time. */
object Pictures {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "pictures").apply { priority = Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())

    /** Calls [done] on the main thread, with null if it is no picture. Larger ones than [side] pixels are read smaller. */
    fun read(data: ByteArray, side: Int, done: (Bitmap?) -> Unit) = work(done) {
        read(side) { BitmapFactory.decodeByteArray(data, 0, data.size, it) }
    }

    fun read(file: File, side: Int, done: (Bitmap?) -> Unit) = work(done) {
        read(side) { BitmapFactory.decodeFile(file.path, it) }
    }

    private fun work(done: (Bitmap?) -> Unit, read: () -> Bitmap?) {
        worker.execute {
            val picture = try {
                read()
            } catch (e: OutOfMemoryError) {
                Log.w("Welle", "No memory for a picture")
                null
            }
            main.post { done(picture) }
        }
    }

    private fun read(side: Int, decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= side) options.inSampleSize *= 2
        return decode(options)
    }
}
