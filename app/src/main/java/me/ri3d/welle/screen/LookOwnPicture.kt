package me.ri3d.welle.screen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import android.util.Log
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.errands
import me.ri3d.welle.ui.Pictures
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** The listener's own picture for behind the slideshow. All work is done away from the main thread, which gets the answers. */
internal class OwnPicture(private val file: File) {
    enum class Outcome { KEPT, NO_PICTURE, NOT_SAVED }

    fun exists(done: (Boolean) -> Unit) = work {
        val yes = file.isFile
        main.post { done(yes) }
    }

    /** Reads the picture for a view of [side] pixels. There is no answer if the listener has none. */
    fun read(side: Int, done: (Bitmap?) -> Unit) = work { if (file.isFile) Pictures.read(file, side, done) }

    /** Keeps a copy of a picture that was chosen: upright and not larger than a screen needs. */
    fun take(from: PickedFile, done: (Outcome) -> Unit) = work {
        val outcome = try {
            if (isPicture(from)) keep(from) else Outcome.NO_PICTURE
        } catch (e: Exception) { // Also what the app throws that the file comes from.
            Log.w("Welle", "The picture was not saved: $e")
            Outcome.NOT_SAVED
        } catch (e: OutOfMemoryError) {
            Log.w("Welle", "No memory for the picture")
            Outcome.NO_PICTURE
        }
        main.post { done(outcome) }
    }

    /** Looks only at the first bytes, for what was chosen may as well be a long film. */
    private fun isPicture(from: PickedFile): Boolean = try {
        from.open().use { sizeOf { options -> BitmapFactory.decodeStream(it, null, options) } } != null
    } catch (e: Exception) {
        Log.w("Welle", "The picture cannot be read: $e")
        false
    }

    private fun keep(from: PickedFile): Outcome {
        val copy = File(file.path + ".copy")
        val draft = File(file.path + ".new")
        try {
            file.parentFile?.mkdirs()
            from.open().use { source -> copy.outputStream().use { source.copyTo(it) } }
            val picture = decode(copy) ?: return Outcome.NO_PICTURE
            FileOutputStream(draft).use {
                val written = picture.compress(if (picture.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)
                it.fd.sync()
                if (!written) throw IOException("$draft is not complete")
            }
            if (!draft.renameTo(file)) throw IOException("$draft cannot be renamed")
            return Outcome.KEPT
        } finally {
            copy.delete()
            draft.delete()
        }
    }

    private fun decode(copy: File): Bitmap? {
        val size = sizeOf { BitmapFactory.decodeFile(copy.path, it) } ?: return null
        val options = BitmapFactory.Options().apply { inSampleSize = PictureSize.sample(size.outWidth, size.outHeight) }
        val read = BitmapFactory.decodeFile(copy.path, options) ?: return null
        val turn = if (size.outMimeType == "image/jpeg") PictureSize.turn(orientation(copy)) else 0f
        val scale = PictureSize.scale(read.width, read.height)
        if (turn == 0f && scale == 1f) return read
        val matrix = Matrix().apply {
            setScale(scale, scale)
            postRotate(turn)
        }
        return Bitmap.createBitmap(read, 0, 0, read.width, read.height, matrix, true)
    }

    private fun sizeOf(decode: (BitmapFactory.Options) -> Unit): BitmapFactory.Options? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(options)
        return options.takeIf { it.outWidth > 0 && it.outHeight > 0 }
    }

    private fun orientation(copy: File) = try {
        ExifInterface(copy.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private companion object {
        val work = errands("own picture")
        val main = Handler(Looper.getMainLooper())
    }
}

/** How large the own picture is kept, and how it is turned upright. */
internal object PictureSize {
    /** The longer side, in pixels. */
    const val MOST = 1600

    /** One in how many pixels to read. The rest of the way is left to [scale], which looks better but needs more memory. */
    fun sample(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > MOST * 3 / 2) sample *= 2
        return sample
    }

    /** How much smaller a picture has to become; small ones stay as they are. */
    fun scale(width: Int, height: Int): Float = minOf(1f, MOST / maxOf(width, height).toFloat())

    /** The degrees that a photo has to be turned: cameras save it as the sensor saw it and note how they were held. */
    fun turn(orientation: Int): Float = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
}
