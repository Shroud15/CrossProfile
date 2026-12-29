package com.shroud.crossprofile.core.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.Image
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Efficient screenshot resizing, JPEG compression, and temporary file cleanup utilities.
 */
object ImageUtils {

    private const val DEFAULT_MAX_DIMENSION = 960
    private const val DEFAULT_JPEG_QUALITY = 68

    /**
     * Converts an RGBA_8888 [Image] from [android.media.ImageReader] into a scaled JPEG ByteArray,
     * immediately recycling intermediate bitmaps to avoid memory spikes.
     */
    fun imageToCompressedJpeg(
        image: Image,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): ByteArray {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width

        val fullBitmap = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888
        )
        buffer.rewind()
        fullBitmap.copyPixelsFromBuffer(buffer)

        val cropped = if (rowPadding > 0) {
            Bitmap.createBitmap(fullBitmap, 0, 0, image.width, image.height).also {
                fullBitmap.recycle()
            }
        } else {
            fullBitmap
        }

        return try {
            bitmapToCompressedJpeg(cropped, maxDimension, quality)
        } finally {
            if (!cropped.isRecycled) cropped.recycle()
        }
    }

    fun bitmapToCompressedJpeg(
        bitmap: Bitmap,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): ByteArray {
        val longest = max(bitmap.width, bitmap.height)
        val scaled = if (longest > maxDimension) {
            val scale = maxDimension.toFloat() / longest.toFloat()
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        val stream = ByteArrayOutputStream()
        try {
            scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 95), stream)
            return stream.toByteArray()
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    fun recompressBytes(
        rawBytes: ByteArray,
        maxDimension: Int = DEFAULT_MAX_DIMENSION,
        quality: Int = DEFAULT_JPEG_QUALITY
    ): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val longest = max(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longest / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            ?: return rawBytes
        return try {
            bitmapToCompressedJpeg(decoded, maxDimension, quality)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun cleanupTempFiles(cacheDir: File) {
        runCatching {
            val dir = File(cacheDir, "crossprofile_tmp")
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
    }

    /**
     * Saves a legible local screenshot for History detail & full-screen viewing.
     * Captures are already resized to ~960px @ quality 68 (~45–85 KB), so write directly
     * when <= 1080px to avoid blurry downscaling and double JPEG re-compression.
     */
    fun saveHistoryThumbnail(filesDir: File, jpegBytes: ByteArray): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, bounds)
            val longest = max(bounds.outWidth, bounds.outHeight)
            val bytesToSave = if (longest > 1080) {
                recompressBytes(jpegBytes, maxDimension = 1080, quality = 78)
            } else {
                jpegBytes
            }
            val dir = File(filesDir, "history_thumbs").apply { mkdirs() }
            val file = File(dir, "thumb_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}.jpg")
            file.writeBytes(bytesToSave)
            file.absolutePath
        }.getOrNull()
    }

    /**
     * Decodes an image file safely with power-of-2 downsampling capped near [maxDimension].
     */
    fun decodeSampledBitmap(path: String, maxDimension: Int): Bitmap? {
        if (path.isBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val longest = max(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sampleSize = 1
            while (longest / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).takeIf { it.exists() }?.delete() }
    }

    fun clearHistoryThumbnails(filesDir: File) {
        runCatching {
            val dir = File(filesDir, "history_thumbs")
            if (dir.exists()) dir.deleteRecursively()
        }
    }
}
