package ua.POE.Task_abon.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shrinks a camera photo to about [TARGET_BYTES] before it is uploaded.
 *
 * The photo is scaled so its long side is at most [MAX_SIDE] px, rotated according
 * to its EXIF orientation, and saved with the highest JPEG quality that still fits
 * the target size. If even [MIN_QUALITY] is too big, the image is scaled down a bit
 * more and tried again.
 */
object ImageCompressor {

    const val TARGET_BYTES = 100 * 1024
    private const val MAX_SIDE = 1280
    private const val MIN_SIDE = 640
    private const val MIN_QUALITY = 40
    private const val MAX_QUALITY = 90

    /**
     * Writes a compressed copy of [uri] to [outFile].
     * Returns false if the image could not be decoded (caller should fall back to the original).
     */
    fun compress(context: Context, uri: Uri, outFile: File): Boolean {
        val resolver = context.contentResolver

        // 1. Read dimensions only
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        stream.use { BitmapFactory.decodeStream(it, null, bounds) } // returns null by design; fills bounds
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false

        // 2. Decode reduced by a power of two, staying at or above MAX_SIDE
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false

        // 3. Exact scale to MAX_SIDE + EXIF rotation in one pass
        val rotation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        var bitmap = transform(decoded, MAX_SIDE, rotation)

        // 4. Highest quality that fits; shrink further if needed
        try {
            while (true) {
                val bytes = bestJpegUnder(bitmap, TARGET_BYTES)
                if (bytes != null || max(bitmap.width, bitmap.height) <= MIN_SIDE) {
                    outFile.writeBytes(bytes ?: jpeg(bitmap, MIN_QUALITY))
                    return true
                }
                val smaller = (max(bitmap.width, bitmap.height) * 0.8f).roundToInt()
                bitmap = transform(bitmap, smaller, 0)
            }
        } finally {
            bitmap.recycle()
        }
    }

    /** Scales so the long side is at most [maxSide] and rotates; recycles [src] if a new bitmap is made. */
    private fun transform(src: Bitmap, maxSide: Int, rotation: Int): Bitmap {
        val scale = maxSide.toFloat() / max(src.width, src.height)
        if (scale >= 1f && rotation == 0) return src
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotation != 0) postRotate(rotation.toFloat())
        }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (out !== src) src.recycle()
        return out
    }

    /** Binary search for the highest quality whose JPEG is <= [limit] bytes; null if none fits. */
    private fun bestJpegUnder(bitmap: Bitmap, limit: Int): ByteArray? {
        var lo = MIN_QUALITY
        var hi = MAX_QUALITY
        var best: ByteArray? = null
        while (lo <= hi) {
            val q = (lo + hi) / 2
            val bytes = jpeg(bitmap, q)
            if (bytes.size <= limit) {
                best = bytes
                lo = q + 1
            } else {
                hi = q - 1
            }
        }
        return best
    }

    private fun jpeg(bitmap: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
}
