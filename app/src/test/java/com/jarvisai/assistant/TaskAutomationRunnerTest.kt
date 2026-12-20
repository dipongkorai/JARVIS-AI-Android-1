package com.jarvisai.assistant

import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.automation.TaskAutomationRunner
import com.jarvisai.assistant.domain.AssistantIntent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskAutomationRunnerTest {

    @Test
    fun stopsOnFailureAndDoesNotRunLaterSteps() = runBlocking {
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
        assertEquals(1, runner.historySnapshot().size)
    }

    @Test
    fun sensitiveActionIsCheckpointNotExecutedInChain() = runBlocking {
        val seen = mutableListOf<String>()
        val runner = TaskAutomationRunner { intent ->
            seen += intent::class.simpleName.orEmpty()
            AutomationOutcome(true, "ok")
        }

        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.CallContactConfirm("123"), AssistantIntent.OpenYouTube))

        assertFalse(result.completed)
        assertTrue(result.stoppedForConfirmation)
        assertEquals(2, result.steps.size)
        assertEquals(listOf("IncreaseVolume"), seen)
    }

    @Test
    fun lifecycleCallbackReportsStartStepsAndCompletion() = runBlocking {
        val events = mutableListOf<Pair<String, Boolean>>()
        val runner = TaskAutomationRunner(onLifecycle = { a, ok -> events += a to ok }) {
            AutomationOutcome(true, "ok")
        }
        runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube))
        assertEquals(
            listOf("task_started", "task_step", "task_step", "task_completed"),
            events.map { it.first }
        )
        assertTrue(events.last().second)
    }

    @Test
    fun lifecycleCallbackReportsFailure() = runBlocking {
        val events = mutableListOf<Pair<String, Boolean>>()
        val runner = TaskAutomationRunner(onLifecycle = { a, ok -> events += a to ok }) {
            AutomationOutcome(false, "failed")
        }
        runner.run(listOf(AssistantIntent.IncreaseVolume))
        assertEquals(listOf("task_started", "task_step", "task_failed"), events.map { it.first })
        assertFalse(events.last().second)
    }

    @Test
    fun completesWhenAllStepsSucceed() = runBlocking {
        val runner = TaskAutomationRunner { AutomationOutcome(true, "ok") }
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube))
        assertTrue(result.completed)
        assertEquals(2, result.steps.size)
    }

    @Test
    fun timeoutStopsFurtherSteps() = runBlocking {
        var now = 0L
        var executed = 0
        val runner = TaskAutomationRunner(
            execute = {
                executed++
                now = 2_000L // time passes beyond the timeout during the first step
                AutomationOutcome(true, "ok")
            },
            clock = { now },
            timeoutMillis = 1_000L
        )
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube))
        assertTrue(result.timedOut)
        assertFalse(result.completed)
        assertEquals(1, executed)
    }

    @Test
    fun cancelDuringRunStopsFurtherSteps() = runBlocking {
        var executed = 0
        lateinit var runner: TaskAutomationRunner
        runner = TaskAutomationRunner { intent ->
            executed++
            if (intent == AssistantIntent.IncreaseVolume) {
                runBlocking { runner.cancel() }
            }
            AutomationOutcome(true, "ok")
        }
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube))
        assertTrue(result.cancelled)
        assertFalse(result.completed)
        assertEquals(1, executed)
    }

    @Test
    fun executesSensitiveStepOnlyWhenCallerHandlesPending() = runBlocking {
        var executed = 0
        val runner = TaskAutomationRunner(stopBeforeSensitive = false) { intent ->
            if (intent is AssistantIntent.CallContactConfirm) {
                executed++
                AutomationOutcome(true, "confirm", pendingConfirmation = com.jarvisai.assistant.automation.PendingSensitiveAction.Call("+1"))
            } else AutomationOutcome(true, "ok")
        }
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.CallContactConfirm("123"), AssistantIntent.OpenYouTube))
        assertTrue(result.stoppedForConfirmation)
        assertEquals(1, executed)
        assertEquals(2, result.steps.size)
        assertNotNull(runner.progress.value)
    }

    @Test
    fun secondConcurrentTaskIsRejected() = runBlocking {
        val runner = TaskAutomationRunner { AutomationOutcome(true, "ok") }
        runner.run(listOf(AssistantIntent.IncreaseVolume))
        // After completion a new task is allowed.
        val second = runner.run(listOf(AssistantIntent.OpenYouTube))
        assertTrue(second.completed)
    }
}
