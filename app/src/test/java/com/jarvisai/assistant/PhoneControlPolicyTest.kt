package com.jarvisai.assistant

import com.jarvisai.assistant.automation.PhoneControlPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneControlPolicyTest {

    @Test
    fun volumePercentAndLevelMappingAreBounded() {
        assertEquals(0, PhoneControlPolicy.percentToStreamLevel(-10, 15))
        assertEquals(15, PhoneControlPolicy.percentToStreamLevel(100, 15))
        assertEquals(7, PhoneControlPolicy.percentToStreamLevel(50, 15))
        assertEquals(0, PhoneControlPolicy.streamLevelToPercent(0, 15))
        assertEquals(100, PhoneControlPolicy.streamLevelToPercent(15, 15))
        assertEquals(0, PhoneControlPolicy.streamLevelToPercent(0, 0))
    }

    @Test
    fun brightnessMappingClampsSafely() {
        // 0% is clamped to safe minimum 5% => 12 raw (5/100*255)
        assertEquals(12, PhoneControlPolicy.brightnessPercentToRaw(0))
        assertEquals(12, PhoneControlPolicy.brightnessPercentToRaw(5))
        assertEquals(255, PhoneControlPolicy.brightnessPercentToRaw(100))
        assertEquals(0, PhoneControlPolicy.brightnessRawToPercent(0))
        assertEquals(100, PhoneControlPolicy.brightnessRawToPercent(255))
    }

    @Test
    fun flashlightSuccessRequiresHardwareAndOperationSuccess() {
        assertTrue(PhoneControlPolicy.canClaimFlashlightSuccess(hardwareAvailable = true, operationSucceeded = true))
        assertFalse(PhoneControlPolicy.canClaimFlashlightSuccess(hardwareAvailable = false, operationSucceeded = true))
        assertFalse(PhoneControlPolicy.canClaimFlashlightSuccess(hardwareAvailable = true, operationSucceeded = false))
    }
}
