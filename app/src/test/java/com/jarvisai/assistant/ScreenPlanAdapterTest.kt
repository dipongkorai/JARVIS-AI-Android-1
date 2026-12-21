package com.jarvisai.assistant

import com.jarvisai.assistant.automation.AssistantIntent
import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenPlanAdapter
import com.jarvisai.assistant.automation.ScreenSnapshot
import com.jarvisai.assistant.domain.AssistantIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenPlanAdapterTest {

    private fun snap(vararg elements: ScreenElement, pkg: String = "com.example") =
        ScreenSnapshot(pkg, "Example", elements.toList(), 1L)

    @Test
    fun validPlanIsReturned() {
        val plan = listOf(AssistantIntent.AccessibilityTapText("Inbox"))
        val snapshot = snap(ScreenElement(text = "Inbox", clickable = true))
        val result = ScreenPlanAdapter.build(plan, snapshot)
        assertEquals(plan, result)
    }

    @Test
    fun emptyPlanIsRejected() {
        assertNull(ScreenPlanAdapter.build(emptyList(), snap()))
    }

    @Test
    fun nullSnapshotIsRejected() {
        assertNull(ScreenPlanAdapter.build(listOf(AssistantIntent.IncreaseVolume), null))
    }

    @Test
    fun protectedScreenIsRejected() {
        val snapshot = snap(ScreenElement(text = "Home"))
        val result = ScreenPlanAdapter.build(listOf(AssistantIntent.AccessibilityTapText("Home")), snapshot.copy(packageName = "com.bank"))
        assertNull(result)
    }

    @Test
    fun ambiguousTargetIsRejected() {
        val snapshot = snap(ScreenElement(text = "Search", clickable = true), ScreenElement(text = "Search settings", clickable = true))
        val result = ScreenPlanAdapter.build(listOf(AssistantIntent.AccessibilityTapText("Search")), snapshot)
        assertNull(result)
    }

    @Test
    fun missingTargetIsRejected() {
        val snapshot = snap(ScreenElement(text = "Chats"))
        val result = ScreenPlanAdapter.build(listOf(AssistantIntent.AccessibilityTapText("Nowhere")), snapshot)
        assertNull(result)
    }

    @Test
    fun sensitiveActionIsRejected() {
        val snapshot = snap(ScreenElement(text = "Chats"))
        val result = ScreenPlanAdapter.build(listOf(AssistantIntent.CallContactConfirm("123")), snapshot)
        assertNull(result)
    }

    @Test
    fun secureEditableTargetIsRejected() {
        val snapshot = snap(ScreenElement(text = "Name", editable = true, password = true))
        val result = ScreenPlanAdapter.build(listOf(AssistantIntent.AccessibilityTypeText("x")), snapshot)
        assertNull(result)
    }
}
