package com.jarvisai.assistant

import com.jarvisai.assistant.domain.vision.CloudVisionGateResult
import com.jarvisai.assistant.domain.vision.ImageValidationResult
import com.jarvisai.assistant.domain.vision.VisionImagePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionImagePolicyTest {

    @Test
    fun rejectsEmptyOrCorruptDimensions() {
        assertTrue(VisionImagePolicy.validateMetadata(0, 100) is ImageValidationResult.Invalid)
        assertTrue(VisionImagePolicy.validateMetadata(100, -1) is ImageValidationResult.Invalid)
    }

    @Test
    fun rejectsEmptyAndOversizedFiles() {
        assertTrue(VisionImagePolicy.validateMetadata(100, 100, 0L) is ImageValidationResult.Invalid)
        assertTrue(VisionImagePolicy.validateMetadata(100, 100, VisionImagePolicy.MAX_IMAGE_BYTES + 1) is ImageValidationResult.Invalid)
        assertEquals(ImageValidationResult.Valid, VisionImagePolicy.validateMetadata(100, 100, 1000L))
    }

    @Test
    fun computesSampleSizeAndScaledDimensions() {
        assertEquals(1, VisionImagePolicy.computeSampleSize(800, 600))
        assertEquals(2, VisionImagePolicy.computeSampleSize(2049, 600))
        assertEquals(1024 to 768, VisionImagePolicy.computeScaledDimensions(2048, 1536))
        assertEquals(500 to 400, VisionImagePolicy.computeScaledDimensions(500, 400))
        assertEquals(0 to 0, VisionImagePolicy.computeScaledDimensions(0, 100))
    }

    @Test
    fun cloudGateRequiresExplicitConsent() {
        assertEquals(
            CloudVisionGateResult.ConsentRequired,
            VisionImagePolicy.evaluateCloudGate(explicitConsentGranted = false, hasApiKey = true, isLocalProvider = false, networkAvailable = true)
        )
    }

    @Test
    fun cloudGateBlocksMissingCredentialsAndOffline() {
        assertEquals(
            CloudVisionGateResult.MissingCredentials,
            VisionImagePolicy.evaluateCloudGate(explicitConsentGranted = true, hasApiKey = false, isLocalProvider = false, networkAvailable = true)
        )
        assertEquals(
            CloudVisionGateResult.Offline,
            VisionImagePolicy.evaluateCloudGate(explicitConsentGranted = true, hasApiKey = true, isLocalProvider = false, networkAvailable = false)
        )
        assertEquals(
            CloudVisionGateResult.Allowed,
            VisionImagePolicy.evaluateCloudGate(explicitConsentGranted = true, hasApiKey = true, isLocalProvider = false, networkAvailable = true)
        )
    }

    @Test
    fun localProviderDoesNotRequireApiKeyOrNetwork() {
        assertEquals(
            CloudVisionGateResult.Allowed,
            VisionImagePolicy.evaluateCloudGate(explicitConsentGranted = true, hasApiKey = false, isLocalProvider = true, networkAvailable = false)
        )
    }
}
