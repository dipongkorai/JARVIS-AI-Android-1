package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent

data class TaskStepResult(
    val index: Int,
    val intent: AssistantIntent,
    val outcome: AutomationOutcome
)

data class TaskRunResult(
    val steps: List<TaskStepResult>,
    val completed: Boolean,
    val stoppedForConfirmation: Boolean,
    val stoppedForFailure: Boolean
)

/**
 * Sequential multi-step executor (S15.7 foundation).
 * - Stops on confirmation-required action (returns pending confirmation).
 * - Stops on failure.
 * - Never retries external actions automatically.
 */
class TaskAutomationRunner(
    private val execute: (AssistantIntent) -> AutomationOutcome
) {
    fun run(intents: List<AssistantIntent>): TaskRunResult {
        val results = mutableListOf<TaskStepResult>()
        for ((index, intent) in intents.withIndex()) {
            val outcome = execute(intent)
            results += TaskStepResult(index = index, intent = intent, outcome = outcome)
            if (outcome.pendingConfirmation != null || outcome.disambiguation != null) {
                return TaskRunResult(results, completed = false, stoppedForConfirmation = true, stoppedForFailure = false)
            }
            if (!outcome.success) {
                return TaskRunResult(results, completed = false, stoppedForConfirmation = false, stoppedForFailure = true)
            }
        }
        return TaskRunResult(results, completed = true, stoppedForConfirmation = false, stoppedForFailure = false)
    }
}
