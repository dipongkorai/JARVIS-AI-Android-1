package com.jarvisai.assistant.automation

/**
 * Real execution state of the Universal Screen Agent (S16.5).
 *
 * UNDERSTANDING and PLANNING are only reported when there is an actual
 * understanding/planning signal; the reducer never invents them.
 */
enum class ScreenAgentState {
    IDLE,
    OBSERVING,
    UNDERSTANDING,
    PLANNING,
    WAITING_CONFIRMATION,
    EXECUTING,
    VERIFYING,
    PAUSED,
    BLOCKED,
    ERROR
}

data class ScreenAgentStateInput(
    val captureState: ScreenCaptureState = ScreenCaptureState.IDLE,
    val protectedScreen: Boolean = false,
    val task: TaskRunResult? = null,
    val taskRunning: Boolean = false,
    val hasError: Boolean = false
)

/**
 * Pure reducer from real service/task state to one visible orb state.
 * Impossible or unobserved states are never produced.
 */
object ScreenAgentStateReducer {

    fun reduce(input: ScreenAgentStateInput): ScreenAgentState {
        if (input.hasError) return ScreenAgentState.ERROR
        if (input.protectedScreen) return ScreenAgentState.BLOCKED

        val task = input.task
        if (task != null) {
            when {
                task.cancelled -> return ScreenAgentState.IDLE
                task.timedOut -> return ScreenAgentState.ERROR
                task.stoppedForConfirmation -> return ScreenAgentState.WAITING_CONFIRMATION
                task.stoppedForFailure -> return ScreenAgentState.ERROR
                task.completed -> return ScreenAgentState.IDLE
            }
            if (input.taskRunning) {
                val last = task.steps.lastOrNull()
                return when {
                    last == null -> ScreenAgentState.PLANNING
                    last.verification == StepVerification.UNVERIFIED -> ScreenAgentState.VERIFYING
                    else -> ScreenAgentState.EXECUTING
                }
            }
        }

        return when (input.captureState) {
            ScreenCaptureState.CAPTURING -> ScreenAgentState.OBSERVING
            ScreenCaptureState.PAUSED -> ScreenAgentState.PAUSED
            ScreenCaptureState.AWAITING_CONSENT -> ScreenAgentState.OBSERVING
            ScreenCaptureState.IDLE, ScreenCaptureState.STOPPED -> ScreenAgentState.IDLE
        }
    }

    /** Short user-facing explanation; never claims unverified success. */
    fun describe(state: ScreenAgentState, task: TaskRunResult? = null): String = when (state) {
        ScreenAgentState.IDLE -> "Idle"
        ScreenAgentState.OBSERVING -> "Observing the approved screen"
        ScreenAgentState.UNDERSTANDING -> "Understanding the screen"
        ScreenAgentState.PLANNING -> "Planning the next step"
        ScreenAgentState.WAITING_CONFIRMATION -> task?.statusMessage?.ifBlank { "Waiting for your confirmation" } ?: "Waiting for your confirmation"
        ScreenAgentState.EXECUTING -> "Executing a step"
        ScreenAgentState.VERIFYING -> "Verifying the result on screen"
        ScreenAgentState.PAUSED -> "Paused"
        ScreenAgentState.BLOCKED -> "Blocked: protected screen"
        ScreenAgentState.ERROR -> task?.statusMessage?.ifBlank { "Error" } ?: "Error"
    }
}
