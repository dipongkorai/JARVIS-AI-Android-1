package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantToolRouterTest {

    @Test
    fun flashlightToolMapsToIntent() {
        val result = AssistantToolRouter.intentForTool("control_flashlight", "{\"enabled\":true}")
        assertTrue(result.isSuccess)
        assertEquals(AssistantIntent.Flashlight(true), result.getOrNull())
    }

    @Test
    fun launchAppToolMapsToLaunchIntent() {
        val result = AssistantToolRouter.intentForTool("launch_app", "{\"app_name\":\"Facebook\"}")
        assertTrue(result.isSuccess)
        assertEquals(AssistantIntent.LaunchAppByName("Facebook"), result.getOrNull())
    }

    @Test
    fun settingsToolMapsToWifiSettings() {
        val result = AssistantToolRouter.intentForTool("open_android_settings", "{\"target\":\"wifi\"}")
        assertTrue(result.isSuccess)
        assertEquals(AssistantIntent.OpenWifiSettings, result.getOrNull())
    }

    @Test
    fun volumeToolMapsToIncrease() {
        val result = AssistantToolRouter.intentForTool("adjust_volume", "{\"action\":\"up\"}")
        assertTrue(result.isSuccess)
        assertEquals(AssistantIntent.IncreaseVolume, result.getOrNull())
    }

    @Test
    fun invalidToolNameFails() {
        val result = AssistantToolRouter.intentForTool("delete_everything", "{}")
        assertTrue(result.isFailure)
    }

    @Test
    fun tapToolRejectsSensitiveTarget() {
        val result = AssistantToolRouter.intentForTool("screen_action", "{\"action\":\"tap_text\",\"target\":\"Send payment\"}")
        assertTrue(result.isFailure)
    }

    @Test
    fun answerUserRequiresText() {
        val result = AssistantToolRouter.intentForTool("answer_user", "{\"text\":\"Hello\"}")
        assertTrue(result.isSuccess)
        assertEquals(AssistantIntent.None, result.getOrNull())
    }
}
