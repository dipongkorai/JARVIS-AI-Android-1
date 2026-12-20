package com.jarvisai.assistant.domain.vision

sealed interface ImageValidationResult {
    data object Valid : ImageValidationResult
    data class Invalid(val reason: String) : ImageValidationResult
}

sealed interface CloudVisionGateResult {
    data object Allowed : CloudVisionGateResult
    data object ConsentRequired : CloudVisionGateResult
    data object MissingCredentials : CloudVisionGateResult
    data object Offline : CloudVisionGateResult
}

/**
 * Pure image validation, downscaling math, and cloud-processing consent policy (S15.5).
 * No image ever leaves the device without explicit user consent and valid network/provider setup.
 */
object VisionImagePolicy {
    const val MAX_IMAGE_BYTES: Long = 10L * 1024L * 1024L
    const val MAX_PREVIEW_DIMENSION_PX: Int = 1024
    const val JPEG_QUALITY: Int = 82

    fun validateMetadata(width: Int, height: Int, byteSize: Long? = null): ImageValidationResult {
        if (width <= 0 || height <= 0) {
            return ImageValidationResult.Invalid("Invalid or corrupt image (empty dimensions).")
        }
        if (byteSize != null && byteSize <= 0L) {
            return ImageValidationResult.Invalid("Selected image file is empty.")
        }
        if (byteSize != null && byteSize > MAX_IMAGE_BYTES) {
            return ImageValidationResult.Invalid("Image is too large (max ${MAX_IMAGE_BYTES / (1024 * 1024)} MB).")
        }
        return ImageValidationResult.Valid
    }

    fun computeSampleSize(srcWidth: Int, srcHeight: Int, maxDim: Int = MAX_PREVIEW_DIMENSION_PX): Int {
        var sample = 1
        while (srcWidth / sample > maxDim * 2 || srcHeight / sample > maxDim * 2) {
            sample *= 2
        }
        return sample
    }

    fun computeScaledDimensions(srcWidth: Int, srcHeight: Int, maxDim: Int = MAX_PREVIEW_DIMENSION_PX): Pair<Int, Int> {
        if (srcWidth <= 0 || srcHeight <= 0) return 0 to 0
        if (srcWidth <= maxDim && srcHeight <= maxDim) return srcWidth to srcHeight
        val scale = maxDim.toFloat() / maxOf(srcWidth, srcHeight).toFloat()
        return (srcWidth * scale).toInt().coerceAtLeast(1) to (srcHeight * scale).toInt().coerceAtLeast(1)
    }

    fun evaluateCloudGate(
        explicitConsentGranted: Boolean,
        hasApiKey: Boolean,
        isLocalProvider: Boolean,
        networkAvailable: Boolean
    ): CloudVisionGateResult = when {
        !explicitConsentGranted -> CloudVisionGateResult.ConsentRequired
        !isLocalProvider && !hasApiKey -> CloudVisionGateResult.MissingCredentials
        !isLocalProvider && !networkAvailable -> CloudVisionGateResult.Offline
        else -> CloudVisionGateResult.Allowed
    }
}
