package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenAgentState
import com.jarvisai.assistant.automation.ScreenAgentStateInput
import com.jarvisai.assistant.automation.ScreenAgentStateReducer
import com.jarvisai.assistant.automation.ScreenCaptureState
import com.jarvisai.assistant.automation.StepVerification
import com.jarvisai.assistant.automation.TaskRunResult
import com.jarvisai.assistant.automation.TaskStepResult
import com.jarvisai.assistant.automation.AutomationOutcome
import com.jarvisai.assistant.domain.AssistantIntent
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenAgentStateReducerTest {

    private fun task(
        steps: List<TaskStepResult> = emptyList(),
        completed: Boolean = false,
        confirmation: Boolean = false,
        failure: Boolean = false,
        cancelled: Boolean = false,
        timedOut: Boolean = false
    ) = TaskRunResult(steps, completed, confirmation, failure, cancelled, timedOut, "msg")

    private fun step(verification: StepVerification) = TaskStepResult(
        0, AssistantIntent.IncreaseVolume, AutomationOutcome(true, "ok"), verification = verification
    )

    @Test
    fun idleWithoutCapture() {
        assertEquals(ScreenAgentState.IDLE, ScreenAgentStateReducer.reduce(ScreenAgentStateInput()))
    }

    @Test
    fun capturingMeansObserving() {
        assertEquals(
            ScreenAgentState.OBSERVING,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(captureState = ScreenCaptureState.CAPTURING))
        )
    }

    @Test
    fun protectedScreenAlwaysBlocks() {
        assertEquals(
            ScreenAgentState.BLOCKED,
            ScreenAgentStateReducer.reduce(
                ScreenAgentStateInput(captureState = ScreenCaptureState.CAPTURING, protectedScreen = true)
            )
        )
    }

    @Test
    fun errorsWinOverEverything() {
        assertEquals(
            ScreenAgentState.ERROR,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(hasError = true, protectedScreen = true))
        )
    }

    @Test
    fun taskStatesComeFromRealResultFlags() {
        assertEquals(
            ScreenAgentState.WAITING_CONFIRMATION,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(task = task(confirmation = true)))
        )
        assertEquals(
            ScreenAgentState.ERROR,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(task = task(failure = true)))
        )
        assertEquals(
            ScreenAgentState.IDLE,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(task = task(completed = true)))
        )
    }

    @Test
    fun runningTaskIsExecutingOrVerifying() {
        assertEquals(
            ScreenAgentState.EXECUTING,
            ScreenAgentStateReducer.reduce(
                ScreenAgentStateInput(task = task(steps = listOf(step(StepVerification.VERIFIED))), taskRunning = true)
            )
        )
        assertEquals(
            ScreenAgentState.VERIFYING,
            ScreenAgentStateReducer.reduce(
                ScreenAgentStateInput(task = task(steps = listOf(step(StepVerification.UNVERIFIED))), taskRunning = true)
            )
        )
    }

    @Test
    fun pausedCaptureIsPaused() {
        assertEquals(
            ScreenAgentState.PAUSED,
            ScreenAgentStateReducer.reduce(ScreenAgentStateInput(captureState = ScreenCaptureState.PAUSED))
        )
    }

    @Test
    fun understandingAndPlanningAreNeverFabricated() {
        // No input combination without a real signal should produce these.
        val states = ScreenCaptureState.entries.flatMap { capture ->
            listOf(false, true).map { protected ->
                ScreenAgentStateReducer.reduce(ScreenAgentStateInput(capture, protected))
            }
        }
        assertEquals(false, ScreenAgentState.UNDERSTANDING in states)
    }
}
