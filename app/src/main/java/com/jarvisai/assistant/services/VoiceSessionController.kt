package com.jarvisai.assistant.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceSessionState {
    STOPPED,
    IDLE,
    LISTENING,
    HEARING,
    THINKING,
    EXECUTING,
    SPEAKING,
    PAUSED,
    ERROR
}

data class VoiceSessionSnapshot(
    val state: VoiceSessionState = VoiceSessionState.STOPPED,
    val sessionId: Long = 0L,
    val detail: String = "Stopped",
    val error: String? = null,
    val updatedAtMillis: Long = 0L
)

/**
 * Authoritative voice-session state holder. Services/ViewModels/UI should publish/observe this
 * instead of inventing separate states. Transitions are validated to prevent stale regressions.
 */
object VoiceSessionController {
    private val _state = MutableStateFlow(VoiceSessionSnapshot())
    val state: StateFlow<VoiceSessionSnapshot> = _state.asStateFlow()

    @Synchronized
    fun start(sessionId: Long = System.currentTimeMillis(), detail: String = "Session started"): VoiceSessionSnapshot {
        return transition(VoiceSessionState.IDLE, sessionId = sessionId, detail = detail, error = null, force = true)
    }

    @Synchronized
    fun transition(
        next: VoiceSessionState,
        sessionId: Long = _state.value.sessionId,
        detail: String = _state.value.detail,
        error: String? = _state.value.error,
        force: Boolean = false
    ): VoiceSessionSnapshot {
        val current = _state.value
        if (!force && !canTransition(current.state, next)) return current
        val snapshot = VoiceSessionSnapshot(
            state = next,
            sessionId = if (sessionId == 0L) current.sessionId else sessionId,
            detail = detail,
            error = error,
            updatedAtMillis = System.currentTimeMillis()
        )
        _state.value = snapshot
        return snapshot
    }

    fun canTransition(from: VoiceSessionState, to: VoiceSessionState): Boolean {
        if (from == to) return true
        return when (to) {
            VoiceSessionState.STOPPED -> true
            VoiceSessionState.ERROR -> true
            VoiceSessionState.PAUSED -> from != VoiceSessionState.STOPPED
            VoiceSessionState.IDLE -> from != VoiceSessionState.STOPPED
            VoiceSessionState.LISTENING -> from in setOf(VoiceSessionState.IDLE, VoiceSessionState.HEARING, VoiceSessionState.THINKING, VoiceSessionState.EXECUTING, VoiceSessionState.SPEAKING, VoiceSessionState.PAUSED, VoiceSessionState.ERROR, VoiceSessionState.LISTENING)
            VoiceSessionState.HEARING -> from in setOf(VoiceSessionState.LISTENING, VoiceSessionState.IDLE, VoiceSessionState.SPEAKING, VoiceSessionState.PAUSED)
            VoiceSessionState.THINKING -> from in setOf(VoiceSessionState.HEARING, VoiceSessionState.LISTENING, VoiceSessionState.IDLE)
            VoiceSessionState.EXECUTING -> from in setOf(VoiceSessionState.THINKING, VoiceSessionState.HEARING, VoiceSessionState.LISTENING)
            VoiceSessionState.SPEAKING -> from in setOf(VoiceSessionState.THINKING, VoiceSessionState.EXECUTING, VoiceSessionState.LISTENING, VoiceSessionState.HEARING)
        }
    }
}
