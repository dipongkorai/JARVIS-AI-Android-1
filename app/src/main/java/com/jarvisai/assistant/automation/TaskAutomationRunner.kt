package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How trustworthy the result of one step is. Only VERIFIED is a proven success. */
enum class StepVerification { VERIFIED, UNVERIFIED, NOT_APPLICABLE }

data class TaskStepResult(
    val index: Int,
    val intent: AssistantIntent,
    val outcome: AutomationOutcome,
    val retryable: Boolean = false,
    val verification: StepVerification = StepVerification.NOT_APPLICABLE
)

data class TaskRunResult(
    val steps: List<TaskStepResult>,
    val completed: Boolean,
    val stoppedForConfirmation: Boolean,
    val stoppedForFailure: Boolean,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val statusMessage: String = "",
    /** The foreground app changed unexpectedly; re-plan before doing anything else. */
    val requiresReplan: Boolean = false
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
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeoutMillis: Long = 60_000L,
    private val stopBeforeSensitive: Boolean = true,
    private val onLifecycle: (String, Boolean) -> Unit = { _, _ -> },
    /** Optional live screen reader; when present every step is revalidated and verified. */
    private val captureSnapshot: (() -> ScreenSnapshot?)? = null,
    /** Optional re-planner: replaces the remaining plan after an unexpected app transition. */
    private val replan: ((List<AssistantIntent>) -> List<AssistantIntent>?)? = null,
    /** Maximum number of re-planning attempts per task. */
    private val maxReplanAttempts: Int = 3,
    private val execute: (AssistantIntent) -> AutomationOutcome
) {
    private enum class State { IDLE, RUNNING, PAUSED, CANCELLED, FINISHED }
    private val mutex = Mutex()
    private var state = State.IDLE
    private val _progress = MutableStateFlow<TaskRunResult?>(null)
    /** Live progress of the current/last task, for UI state. */
    val progress: StateFlow<TaskRunResult?> = _progress.asStateFlow()
    private val _isRunning = MutableStateFlow(false)
    /** True only while a task is actually executing. */
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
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
        _isRunning.value = true
        ScreenAgentBus.update(null, running = true)
        onLifecycle("task_started", true)

        val results = mutableListOf<TaskStepResult>()
        var result = TaskRunResult(results, completed = false, stoppedForConfirmation = false, stoppedForFailure = false)

        var plan = intents.toMutableList()
        var index = 0
        var replanAttempts = 0
        while (index < plan.size) {
            val intent = plan[index]
            // A paused task genuinely waits: no step executes until resume or cancel.
            while (mutex.withLock { state } == State.PAUSED) delay(PAUSE_POLL_MS)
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

            // Sensitive action checkpoint: do not execute a consequential action inside a chain
            // unless the caller explicitly handles the returned pending confirmation itself.
            if (stopBeforeSensitive && DeviceActionPolicy.requiresConfirmation(intent)) {
                val checkpoint = AutomationOutcome(
                    success = false,
                    message = "This step needs explicit confirmation. Confirm it separately to continue."
                )
                results += TaskStepResult(index, intent, checkpoint)
                result = result.copy(stoppedForConfirmation = true, statusMessage = checkpoint.message)
                break
            }

            // Observe before acting: never touch a protected screen, and keep the
            // pre-action state so the outcome can be verified afterwards.
            val before = captureSnapshot?.invoke()
            if (before != null) {
                SensitiveScreenPolicy.protectionReason(before)?.let { reason ->
                    val blocked = AutomationOutcome(false, "Blocked: $reason")
                    results += TaskStepResult(index, intent, blocked, verification = StepVerification.NOT_APPLICABLE)
                    result = result.copy(stoppedForFailure = true, statusMessage = blocked.message)
                    return finish(result, results)
                }
            }

            val outcome = execute(intent)
            // One fresh observation after the action, reused for verification and transition checks.
            val after = if (before != null) captureSnapshot?.invoke() else null
            val verification = when {
                before == null -> StepVerification.NOT_APPLICABLE
                after != null && ScreenTargetResolver.changedSince(before, after) -> StepVerification.VERIFIED
                else -> StepVerification.UNVERIFIED
            }
            results += TaskStepResult(index, intent, outcome, verification = verification)
            onLifecycle("task_step", outcome.success)

            // Unexpected app transition: never continue a plan built for another screen.
            val afterPackage = after?.packageName
            if (before != null && afterPackage != null &&
                afterPackage != before.packageName &&
                intent !is AssistantIntent.LaunchAppByName
            ) {
                val remaining = plan.drop(index + 1)
                val replacement = if (replan != null && replanAttempts < maxReplanAttempts) replan(remaining) else null
                if (replacement != null && replacement != remaining) {
                    replanAttempts += 1
                    result = result.copy(
                        statusMessage = "The foreground app changed from ${before.packageName} to $afterPackage. I re-planned the remaining steps for the new screen."
                    )
                    plan = replacement.toMutableList()
                    index = 0
                    continue
                }
                result = result.copy(
                    stoppedForFailure = true,
                    requiresReplan = true,
                    statusMessage = "The foreground app changed from ${before.packageName} to $afterPackage. I stopped so the task can be re-planned for the new screen."
                )
                break
            }
            if (outcome.pendingConfirmation != null || outcome.disambiguation != null) {
                result = result.copy(stoppedForConfirmation = true, statusMessage = outcome.message)
                break
            }
            if (!outcome.success) {
                result = result.copy(stoppedForFailure = true, statusMessage = outcome.message)
                break
            }
            _progress.value = result.copy(steps = results.toList())
            ScreenAgentBus.update(_progress.value, running = true)
            if (index == plan.lastIndex) {
                // An unverified screen outcome is never reported as success.
                result = if (verification == StepVerification.UNVERIFIED) {
                    result.copy(completed = false, statusMessage = "Task executed but the final outcome was not verified.")
                } else {
                    result.copy(completed = true, statusMessage = "Task completed.")
                }
            }
            index += 1
        }

        return finish(result, results)
    }

    private companion object {
        const val PAUSE_POLL_MS = 25L
    }

    private suspend fun finish(result: TaskRunResult, results: List<TaskStepResult>): TaskRunResult {
        onLifecycle(
            when {
                result.cancelled -> "task_cancelled"
                result.timedOut -> "task_timed_out"
                result.completed -> "task_completed"
                else -> "task_failed"
            },
            result.completed
        )
        _isRunning.value = false
        ScreenAgentBus.update(result, running = false)
        mutex.withLock {
            state = State.FINISHED
            _progress.value = result
            synchronized(history) {
                history += result
                while (history.size > 20) history.removeAt(0)
            }
        }
        return result
    }
}
