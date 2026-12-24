package me.ri3d.welle.logo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Makes logos out of pictures and gets them back from their files. Not for the main thread. */
internal interface LogoMaker {
    /**
     * A square logo as PNG, or null when this is no picture or has less than [least] pixels on its longer side.
     * [open] is called several times.
     */
    @Throws(IOException::class)
    fun make(open: () -> InputStream, least: Int): ByteArray?

    fun read(file: File): Bitmap?
}

internal object BitmapMaker : LogoMaker {
    /** Pixels on each side. Smaller pictures stay small, because files do not get better by enlarging. */
    private const val SIZE = 320

    override fun make(open: () -> InputStream, least: Int): ByteArray? = try {
        load(open, least)?.let { picture ->
            val logo = square(picture)
            picture.recycle()
            logo?.let {
                val out = ByteArrayOutputStream()
                val isWritten = it.compress(Bitmap.CompressFormat.PNG, 100, out)
                it.recycle()
                if (isWritten) out.toByteArray() else null
            }
        }
    } catch (e: OutOfMemoryError) {
        Log.w("Welle", "No memory left for a logo")
        null
    }

    @Suppress("DEPRECATION")
    override fun read(file: File): Bitmap? = try {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, options)
        options.inJustDecodeBounds = false
        // Welle's own files are not larger, but those in a backup may have been put there by somebody else.
        options.inSampleSize = share(options, 2 * SIZE)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            // Half the memory, so that twice as many logos stay in it. Such devices show no more colours anyway.
            options.inPreferredConfig = Bitmap.Config.RGB_565
            options.inDither = true
        }
        BitmapFactory.decodeFile(file.path, options)?.also {
            // Tiles are much smaller than the logo; without this it would look ragged on them.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) it.setHasMipMap(true)
        }
    } catch (e: OutOfMemoryError) {
        Log.w("Welle", "No memory left for a logo")
        null
    }

    /** Reads a picture no larger than needed. */
    private fun load(open: () -> InputStream, least: Int): Bitmap? {
        val options = BitmapFactory.Options()
        options.inJustDecodeBounds = true
        open().use { BitmapFactory.decodeStream(it, null, options) }
        val longest = maxOf(options.outWidth, options.outHeight)
        val pixels = options.outWidth.toLong() * options.outHeight
        // Most photos are read in pieces. All other pictures may have to be in memory as a whole.
        val most = if (options.outMimeType == "image/jpeg" && open().use(::isInPieces)) 100_000_000 else 4096 * 4096
        if (minOf(options.outWidth, options.outHeight) <= 0 || longest < least || pixels > most) return null
        options.inJustDecodeBounds = false
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        options.inSampleSize = share(options, SIZE)
        return open().use { BitmapFactory.decodeStream(it, null, options) }
    }

    /** Every how many pixels are needed, so that at least [size] are left on the longer side. */
    private fun share(options: BitmapFactory.Options, size: Int): Int {
        val longest = maxOf(options.outWidth, options.outHeight)
        var each = 1
        while (longest / (each * 2) >= size) each *= 2
        return each
    }

    /** Whether a JPEG goes from the top to the bottom. The other kind comes in several rounds that get better and better. */
    internal fun isInPieces(input: InputStream): Boolean {
        val data = DataInputStream(input.buffered())
        try {
            if (data.readUnsignedShort() != 0xFFD8) return false
            while (true) {
                if (data.readUnsignedByte() != 0xFF) return false
                var kind = 0xFF
                while (kind == 0xFF) kind = data.readUnsignedByte()
                when (kind) {
                    0xC0, 0xC1 -> return true
                    // The picture begins, but in another way. C4, C8 and CC are tables that may come before it.
                    in 0xC2..0xC3, in 0xC5..0xC7, in 0xC9..0xCB, in 0xCD..0xCF, 0xDA -> return false
                }
                var left = data.readUnsignedShort() - 2
                while (left > 0) {
                    val n = data.skipBytes(left)
                    if (n <= 0) return false
                    left -= n
                }
            }
        } catch (e: IOException) {
            return false
        }
    }

    private fun square(picture: Bitmap): Bitmap? {
        val pixels = IntArray(picture.width * picture.height)
        picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
        val plate = LogoPlate.under(pixels, picture.width, picture.height) ?: return null
        val longest = maxOf(plate.width, plate.height)
        val share = 1 - 2 * plate.margin
        val size = minOf(SIZE, Math.ceil(longest / share.toDouble()).toInt())
        val halfWidth = size * share * plate.width / longest / 2
        val halfHeight = size * share * plate.height / longest / 2
        val middle = size / 2f

        val logo = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(logo)
        canvas.drawColor(plate.colour)
        canvas.drawBitmap(
            picture,
            Rect(plate.left, plate.top, plate.right, plate.bottom),
            RectF(middle - halfWidth, middle - halfHeight, middle + halfWidth, middle + halfHeight),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG),
        )
        logo.setHasAlpha(false)
        return logo
    }
}
