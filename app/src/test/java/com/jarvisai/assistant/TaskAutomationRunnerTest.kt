package com.jarvisai.assistant

import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.automation.TaskAutomationRunner
import com.jarvisai.assistant.domain.AssistantIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskAutomationRunnerTest {

    @Test
    fun stopsOnFailureAndDoesNotRunLaterSteps() {
        val seen = mutableListOf<String>()
        val runner = TaskAutomationRunner { intent ->
            seen += intent::class.simpleName.orEmpty()
            when (intent) {
                AssistantIntent.IncreaseVolume -> AutomationOutcome(true, "ok")
                AssistantIntent.OpenYouTube -> AutomationOutcome(false, "failed")
                else -> AutomationOutcome(true, "ok")
            }
        }

        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube, AssistantIntent.OpenInstagram))

        assertFalse(result.completed)
        assertTrue(result.stoppedForFailure)
        assertEquals(2, result.steps.size)
        assertEquals(listOf("IncreaseVolume", "OpenYouTube"), seen)
    }

    @Test
    fun stopsOnConfirmationAndDoesNotExecuteFurther() {
        val seen = mutableListOf<String>()
        val runner = TaskAutomationRunner { intent ->
            seen += intent::class.simpleName.orEmpty()
            if (intent is AssistantIntent.CallContactConfirm) {
                AutomationOutcome(true, "confirm", pendingConfirmation = PendingSensitiveAction.Call("+1"))
            } else {
                AutomationOutcome(true, "ok")
            }
        }

        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.CallContactConfirm("123"), AssistantIntent.OpenYouTube))

        assertFalse(result.completed)
        assertTrue(result.stoppedForConfirmation)
        assertEquals(2, result.steps.size)
        assertEquals(listOf("IncreaseVolume", "CallContactConfirm"), seen)
    }

    @Test
    fun completesWhenAllStepsSucceed() {
        val runner = TaskAutomationRunner { AutomationOutcome(true, "ok") }
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube))
        assertTrue(result.completed)
        assertEquals(2, result.steps.size)
    }
}
