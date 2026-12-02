package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Compresses user-selected photos from the Android Photo Picker into lightweight Base64 JPEGs
 * so chat photos, profile avatars, and group icons sync in real time via Firestore.
 */
object ImageCompressor {
    private const val DEFAULT_MAX_DIMENSION_PX = 720
    private const val DEFAULT_MAX_BASE64_LENGTH = 200_000

    suspend fun compressUriToBase64(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        maxBase64Length: Int = DEFAULT_MAX_BASE64_LENGTH,
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Unable to read selected image."))

            val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOptions)

            val maxSide = max(boundsOptions.outWidth, boundsOptions.outHeight)
            val sampleSize = if (maxSide > maxDimensionPx) {
                (maxSide / maxDimensionPx).coerceAtLeast(1)
            } else {
                1
            }

            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                ?: return@withContext Result.failure(IllegalStateException("Unsupported image format."))

            val scaled = scaleDownIfNeeded(decoded, maxDimensionPx)
            if (scaled !== decoded) decoded.recycle()

            var quality = 74
            var encoded: String
            do {
                val outputStream = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
                encoded = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)
                quality -= 14
            } while (encoded.length > maxBase64Length && quality >= 25)

            scaled.recycle()

            if (encoded.length > 280_000) {
                return@withContext Result.failure(IllegalArgumentException("Image is still too large to send."))
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeBase64ToBitmap(base64: String): Bitmap? {
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimensionPx: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val maxSide = max(width, height)
        if (maxSide <= maxDimensionPx) return bitmap

        val ratio = maxDimensionPx.toFloat() / maxSide.toFloat()
        val targetWidth = (width * ratio).roundToInt().coerceAtLeast(1)
        val targetHeight = (height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }
}
