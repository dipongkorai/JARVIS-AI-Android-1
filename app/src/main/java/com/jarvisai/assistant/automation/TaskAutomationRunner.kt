package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class TaskStepResult(
    val index: Int,
    val intent: AssistantIntent,
    val outcome: AutomationOutcome,
    val retryable: Boolean = false
)

data class TaskRunResult(
    val steps: List<TaskStepResult>,
    val completed: Boolean,
    val stoppedForConfirmation: Boolean,
    val stoppedForFailure: Boolean,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val statusMessage: String = ""
)

/**
 * Sequential multi-step executor (S15.7).
 *
 * Safety rules:
 * - Sensitive actions (DeviceActionPolicy.requiresConfirmation) become checkpoints:
 *   execution stops and the pending confirmation is returned; later steps never run.
 * - Never retries external actions automatically (uncertain side effects).
 * - A task can be paused/resumed/cancelled; a cancelled task never executes again.
 * - Per-step results are kept for progress/history.
 */
class TaskAutomationRunner(
    private val execute: (AssistantIntent) -> AutomationOutcome,
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeoutMillis: Long = 60_000L
) {
    private enum class State { IDLE, RUNNING, PAUSED, CANCELLED, FINISHED }
    private val mutex = Mutex()
    private var state = State.IDLE
    @Volatile private var startedAt: Long = 0L
    private val history = mutableListOf<TaskRunResult>()

    fun historySnapshot(): List<TaskRunResult> = synchronized(history) { history.toList() }

    suspend fun pause() = mutex.withLock {
        if (state == State.RUNNING) state = State.PAUSED
    }

    suspend fun resume() = mutex.withLock {
        if (state == State.PAUSED) state = State.RUNNING
    }

    suspend fun cancel() = mutex.withLock {
        if (state == State.RUNNING || state == State.PAUSED) state = State.CANCELLED
    }

    suspend fun run(intents: List<AssistantIntent>): TaskRunResult {
        mutex.withLock {
            if (state == State.RUNNING || state == State.PAUSED) {
                return TaskRunResult(
                    steps = emptyList(), completed = false, stoppedForConfirmation = false,
                    stoppedForFailure = true, statusMessage = "A task is already running."
                )
            }
            state = State.RUNNING
            startedAt = clock()
        }

        val results = mutableListOf<TaskStepResult>()
        var result = TaskRunResult(results, completed = false, stoppedForConfirmation = false, stoppedForFailure = false)

        for ((index, intent) in intents.withIndex()) {
            // Respect cancellation/pause/timeout before each step.
            val snapshot = mutex.withLock {
                if (clock() - startedAt > timeoutMillis && state == State.RUNNING) state = State.FINISHED
                Triple(state, clock() - startedAt > timeoutMillis, Unit)
            }
            result = when {
                snapshot.first == State.CANCELLED -> result.copy(cancelled = true, statusMessage = "Task cancelled.")
                snapshot.second -> result.copy(timedOut = true, stoppedForFailure = true, statusMessage = "Task timed out.")
                else -> result
            }
            if (result.cancelled || result.timedOut) break

            // Sensitive action checkpoint: do not execute a consequential action inside a chain.
            if (DeviceActionPolicy.requiresConfirmation(intent)) {
                val checkpoint = AutomationOutcome(
                    success = false,
                    message = "This step needs explicit confirmation. Confirm it separately to continue."
                )
                results += TaskStepResult(index, intent, checkpoint)
                result = result.copy(stoppedForConfirmation = true, statusMessage = checkpoint.message)
                break
            }

            val outcome = execute(intent)
            results += TaskStepResult(index, intent, outcome)
            if (!outcome.success) {
                result = result.copy(stoppedForFailure = true, statusMessage = outcome.message)
                break
            }
            if (index == intents.lastIndex) {
                result = result.copy(completed = true, statusMessage = "Task completed.")
            }
        }

        mutex.withLock {
            state = State.FINISHED
            synchronized(history) {
                history += result
                while (history.size > 20) history.removeAt(0)
            }
        }
        return result
    }
}
