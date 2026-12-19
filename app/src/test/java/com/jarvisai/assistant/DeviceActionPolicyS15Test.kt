package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionDisposition
import com.jarvisai.assistant.domain.DeviceActionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceActionPolicyS15Test {

    @Test
    fun accessibilityTapTypeAndLongPressRequireConfirmation() {
        assertEquals(DeviceActionDisposition.REQUIRES_CONFIRMATION, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityTapText("Search")))
        assertEquals(DeviceActionDisposition.REQUIRES_CONFIRMATION, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityTypeText("Hello")))
        assertEquals(DeviceActionDisposition.REQUIRES_CONFIRMATION, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityLongPressText("Search")))
        assertTrue(DeviceActionPolicy.requiresConfirmation(AssistantIntent.AccessibilityTapText("Search")))
        assertTrue(DeviceActionPolicy.requiresConfirmation(AssistantIntent.AccessibilityTypeText("Hello")))
        assertTrue(DeviceActionPolicy.requiresConfirmation(AssistantIntent.AccessibilityLongPressText("Search")))
    }

    @Test
    fun accessibilityReadScrollSwipeAndNavigationRemainDirect() {
        assertEquals(DeviceActionDisposition.EXECUTE_DIRECTLY, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityReadScreen))
        assertEquals(DeviceActionDisposition.EXECUTE_DIRECTLY, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityScrollDown))
        assertEquals(DeviceActionDisposition.EXECUTE_DIRECTLY, DeviceActionPolicy.disposition(AssistantIntent.AccessibilitySwipe("left")))
        assertEquals(DeviceActionDisposition.EXECUTE_DIRECTLY, DeviceActionPolicy.disposition(AssistantIntent.AccessibilityBack))
    }
}
