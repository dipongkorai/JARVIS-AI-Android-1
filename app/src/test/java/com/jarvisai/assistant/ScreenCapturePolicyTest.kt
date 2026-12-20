package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenCapturePolicy
import com.jarvisai.assistant.automation.ScreenCaptureState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenCapturePolicyTest {

    @Test
    fun consentIsRequiredToStartCapturing() {
        assertEquals(ScreenCaptureState.CAPTURING, ScreenCapturePolicy.afterConsentRequest(true))
        assertEquals(ScreenCaptureState.IDLE, ScreenCapturePolicy.afterConsentRequest(false))
    }

    @Test
    fun revocationStopsImmediately() {
        assertEquals(ScreenCaptureState.STOPPED, ScreenCapturePolicy.onRevoked())
        assertFalse(ScreenCapturePolicy.canObserve(ScreenCaptureState.STOPPED, screenProtected = false))
    }

    @Test
    fun protectedScreensBlockObservationAndAutomation() {
        assertFalse(ScreenCapturePolicy.canObserve(ScreenCaptureState.CAPTURING, screenProtected = true))
        assertFalse(ScreenCapturePolicy.canAutomate(ScreenCaptureState.CAPTURING, screenProtected = true, accessibilityConnected = true))
        assertEquals(ScreenCaptureState.PAUSED, ScreenCapturePolicy.nextOnProtectedScreen())
    }

    @Test
    fun automationAlsoRequiresAccessibility() {
        assertFalse(ScreenCapturePolicy.canAutomate(ScreenCaptureState.CAPTURING, screenProtected = false, accessibilityConnected = false))
        assertTrue(ScreenCapturePolicy.canAutomate(ScreenCaptureState.CAPTURING, screenProtected = false, accessibilityConnected = true))
    }

    @Test
    fun pauseResumeRespectsProtection() {
        assertEquals(ScreenCaptureState.PAUSED, ScreenCapturePolicy.onPause(ScreenCaptureState.CAPTURING))
        assertEquals(ScreenCaptureState.CAPTURING, ScreenCapturePolicy.onResume(ScreenCaptureState.PAUSED, screenProtected = false))
        assertEquals(ScreenCaptureState.PAUSED, ScreenCapturePolicy.onResume(ScreenCaptureState.PAUSED, screenProtected = true))
        assertEquals(ScreenCaptureState.STOPPED, ScreenCapturePolicy.onPause(ScreenCaptureState.STOPPED))
    }

    @Test
    fun pausedSessionIsNotActive() {
        assertFalse(ScreenCapturePolicy.isActive(ScreenCaptureState.PAUSED))
        assertTrue(ScreenCapturePolicy.isActive(ScreenCaptureState.CAPTURING))
    }
}
