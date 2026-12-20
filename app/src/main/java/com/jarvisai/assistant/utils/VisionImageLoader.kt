package com.jarvisai.assistant.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.jarvisai.assistant.domain.vision.ImageValidationResult
import com.jarvisai.assistant.domain.vision.VisionImagePolicy
import java.io.ByteArrayOutputStream

/**
 * Android bitmap validation, safe downscaling, and base64 encoding for camera capture & Photo Picker (S15.5).
 */
object VisionImageLoader {

    fun loadAndValidateBitmap(context: Context, uri: Uri): Result<Bitmap> = runCatching {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(chunk)
                if (read <= 0) break
                total += read
                if (total > VisionImagePolicy.MAX_IMAGE_BYTES) {
                    error("Image is too large (max ${VisionImagePolicy.MAX_IMAGE_BYTES / (1024 * 1024)} MB).")
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: error("Could not open selected image.")

        decodeAndScaleBytes(bytes).getOrThrow()
    }

    fun decodeAndScaleBytes(bytes: ByteArray): Result<Bitmap> = runCatching {
        if (bytes.isEmpty()) error("Selected image file is empty.")
        if (bytes.size.toLong() > VisionImagePolicy.MAX_IMAGE_BYTES) {
            error("Image is too large (max ${VisionImagePolicy.MAX_IMAGE_BYTES / (1024 * 1024)} MB).")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        when (val check = VisionImagePolicy.validateMetadata(bounds.outWidth, bounds.outHeight, bytes.size.toLong())) {
            is ImageValidationResult.Invalid -> error(check.reason)
            ImageValidationResult.Valid -> Unit
        }
        val sampleSize = VisionImagePolicy.computeSampleSize(bounds.outWidth, bounds.outHeight)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            ?: error("Invalid or unsupported image format.")
        val (targetW, targetH) = VisionImagePolicy.computeScaledDimensions(decoded.width, decoded.height)
        if (targetW == decoded.width && targetH == decoded.height) {
            decoded
        } else {
            val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            if (scaled !== decoded) decoded.recycle()
            scaled
        }
    }

    fun encodeJpegBase64(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, VisionImagePolicy.JPEG_QUALITY, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
