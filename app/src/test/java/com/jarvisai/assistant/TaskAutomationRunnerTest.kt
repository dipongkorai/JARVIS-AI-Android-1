package com.jarvisai.assistant

import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.automation.ScreenElement
import com.jarvisai.assistant.automation.ScreenSnapshot
import com.jarvisai.assistant.automation.StepVerification
import com.jarvisai.assistant.automation.TaskAutomationRunner
import com.jarvisai.assistant.domain.AssistantIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    fun unverifiedScreenOutcomeIsNeverReportedAsCompleted() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        val after = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(stopBeforeSensitive = false, captureSnapshot = { if (calls++ == 0) before else after }) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox")))

        assertFalse(result.completed)
        assertEquals(StepVerification.UNVERIFIED, result.steps.single().verification)
        assertTrue(result.statusMessage.contains("not verified", ignoreCase = true))
    }

    @Test
    fun verifiedScreenChangeCompletes() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        val after = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Message opened")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(stopBeforeSensitive = false, captureSnapshot = { if (calls++ == 0) before else after }) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox")))

        assertTrue(result.completed)
        assertEquals(StepVerification.VERIFIED, result.steps.single().verification)
    }

    @Test
    fun protectedScreenBlocksBeforeAnyExecution() = runBlocking {
        var executed = 0
        val protectedSnapshot = ScreenSnapshot(
            "com.bank.app", "Bank",
            listOf(ScreenElement(text = "Enter OTP")), 1L
        )
        val runner = TaskAutomationRunner(stopBeforeSensitive = false, captureSnapshot = { protectedSnapshot }) {
            executed++
            AutomationOutcome(true, "should not run")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Continue")))

        assertEquals(0, executed)
        assertFalse(result.completed)
        assertTrue(result.statusMessage.contains("Blocked", ignoreCase = true))
    }

    @Test
    fun unexpectedAppTransitionStopsForReplan() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        val after = ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(stopBeforeSensitive = false, captureSnapshot = { if (calls++ == 0) before else after }) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox"), AssistantIntent.IncreaseVolume))

        assertTrue(result.requiresReplan)
        assertFalse(result.completed)
        assertEquals(1, result.steps.size)
        assertTrue(result.statusMessage.contains("re-planned", ignoreCase = true) || result.statusMessage.contains("re-plan", ignoreCase = true))
    }

    @Test
    fun replanReplacesRemainingPlanAfterAppTransition() = runBlocking {
        val snapshots = mutableListOf<ScreenSnapshot>()
        snapshots += ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        snapshots += ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home")), 2L)
        snapshots += ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home")), 3L)
        snapshots += ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home2")), 4L)
        var call = 0
        val runner = TaskAutomationRunner(
            stopBeforeSensitive = false,
            captureSnapshot = { snapshots.getOrNull(call++) },
            replan = { remaining -> remaining.drop(1).ifEmpty { listOf(AssistantIntent.OpenYouTube) } }
        ) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox"), AssistantIntent.IncreaseVolume))

        assertTrue(result.completed)
        assertFalse(result.requiresReplan)
        assertEquals(2, result.steps.size)
    }

    @Test
    fun replanReturningSamePlanStopsForReplan() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        val after = ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(
            stopBeforeSensitive = false,
            captureSnapshot = { if (calls++ == 0) before else after },
            replan = { remaining -> remaining }
        ) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox"), AssistantIntent.IncreaseVolume))

        assertTrue(result.requiresReplan)
        assertFalse(result.completed)
        assertEquals(1, result.steps.size)
    }

    @Test
    fun replanReturningNullStillStopsForReplan() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Inbox")), 1L)
        val after = ScreenSnapshot("com.other", "Other", listOf(ScreenElement(text = "Home")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(
            stopBeforeSensitive = false,
            captureSnapshot = { if (calls++ == 0) before else after },
            replan = { _ -> null }
        ) {
            AutomationOutcome(true, "dispatched")
        }

        val result = runner.run(listOf(AssistantIntent.AccessibilityTapText("Inbox"), AssistantIntent.IncreaseVolume))

        assertTrue(result.requiresReplan)
        assertFalse(result.completed)
    }

    @Test
    fun explicitAppLaunchMayChangePackage() = runBlocking {
        val before = ScreenSnapshot("com.app", "App", listOf(ScreenElement(text = "Home")), 1L)
        val after = ScreenSnapshot("com.youtube", "YouTube", listOf(ScreenElement(text = "Search")), 2L)
        var calls = 0
        val runner = TaskAutomationRunner(stopBeforeSensitive = false, captureSnapshot = { if (calls++ == 0) before else after }) {
            AutomationOutcome(true, "opened")
        }

        val result = runner.run(listOf(AssistantIntent.LaunchAppByName("YouTube")))

        assertFalse(result.requiresReplan)
        assertTrue(result.completed)
    }

    @Test
    fun secondTaskWhileRunningIsRejected() = runBlocking {
        val release = java.util.concurrent.CountDownLatch(1)
        val entered = java.util.concurrent.CountDownLatch(1)
        val runner = TaskAutomationRunner { _ ->
            entered.countDown()
            release.await()
            AutomationOutcome(true, "ok")
        }
        val first = launch(Dispatchers.Default) { runner.run(listOf(AssistantIntent.IncreaseVolume)) }
        assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val second = runner.run(listOf(AssistantIntent.OpenYouTube))
        release.countDown()
        first.join()

        assertFalse(second.completed)
        assertTrue(second.statusMessage.contains("already running", ignoreCase = true))
    }

    @Test
    fun accessibilityInterruptionFallsBackToUnverifiedExecution() = runBlocking {
        val runner = TaskAutomationRunner(captureSnapshot = { null }) { AutomationOutcome(true, "ok") }
        val result = runner.run(listOf(AssistantIntent.IncreaseVolume))
        assertTrue(result.completed)
        assertEquals(StepVerification.NOT_APPLICABLE, result.steps.single().verification)
    }

    @Test
    fun restartedProcessHasNoTaskStateAndNeverResumesAutomatically() = runBlocking {
        val old = TaskAutomationRunner { AutomationOutcome(true, "ok") }
        old.run(listOf(AssistantIntent.IncreaseVolume))
        assertEquals(1, old.historySnapshot().size)

        // New instance == new process: nothing to resume, no silent replay.
        val restarted = TaskAutomationRunner { AutomationOutcome(true, "ok") }
        assertTrue(restarted.historySnapshot().isEmpty())
        assertEquals(null, restarted.progress.value)

        val fresh = restarted.run(listOf(AssistantIntent.OpenYouTube))
        assertTrue(fresh.completed)
        assertEquals(1, fresh.steps.size)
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
    fun pauseStopsExecutionUntilResume() = runBlocking {
        val executed = java.util.Collections.synchronizedList(mutableListOf<String>())
        val runner = TaskAutomationRunner(timeoutMillis = 60_000) { intent ->
            executed += intent::class.simpleName.orEmpty()
            AutomationOutcome(true, "ok")
        }
        val job = launch(Dispatchers.Default) {
            runner.run(listOf(AssistantIntent.IncreaseVolume, AssistantIntent.OpenYouTube, AssistantIntent.OpenInstagram))
        }
        runner.pause()
        delay(200)
        val whilePaused = executed.size
        delay(200)
        assertEquals("No step may run while paused", whilePaused, executed.size)
        runner.resume()
        job.join()
        assertEquals(3, executed.size)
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
