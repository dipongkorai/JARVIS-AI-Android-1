package com.jarvisai.assistant.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Explicit states shown in the notification, the dashboard and the orb. */
enum class AssistantServiceState {
    RUNNING,
    PAUSED,
    STOPPED,
    PERMISSION_REQUIRED
}

data class ServiceStatus(
    val state: AssistantServiceState = AssistantServiceState.STOPPED,
    val detail: String = "Stopped",
    val lastError: String? = null,
    val foregroundActive: Boolean = false,
    val wakeLockHeld: Boolean = false,
    val updatedAtMillis: Long = 0L
)

enum class ServiceCommand {
    START,
    PAUSE,
    RESUME,
    STOP,
    PERMISSION_MISSING,
    ERROR,
    RECOVER,
    RESTART
}

/** Pure reducer so state transitions are deterministic and unit-testable. */
object ServiceStateReducer {
    fun current(status: ServiceStatus, command: ServiceCommand, detail: String, error: String? = null): ServiceStatus =
        status.copy(
            state = when (command) {
                ServiceCommand.START, ServiceCommand.RESUME, ServiceCommand.RECOVER, ServiceCommand.RESTART -> AssistantServiceState.RUNNING
                ServiceCommand.PAUSE, ServiceCommand.ERROR -> AssistantServiceState.PAUSED
                ServiceCommand.STOP -> AssistantServiceState.STOPPED
                ServiceCommand.PERMISSION_MISSING -> AssistantServiceState.PERMISSION_REQUIRED
            },
            detail = detail,
            lastError = error,
            updatedAtMillis = System.currentTimeMillis()
        )
}

object ServiceStatusBus {
    private val _wake = MutableStateFlow(ServiceStatus())
    val wake: StateFlow<ServiceStatus> = _wake.asStateFlow()

    private val _orb = MutableStateFlow(ServiceStatus())
    val orb: StateFlow<ServiceStatus> = _orb.asStateFlow()

    fun updateWake(command: ServiceCommand, detail: String, error: String? = null) {
        _wake.value = ServiceStateReducer.current(_wake.value, command, detail, error)
    }

    fun updateOrb(command: ServiceCommand, detail: String, error: String? = null) {
        _orb.value = ServiceStateReducer.current(_orb.value, command, detail, error)
    }

    fun updateWakeRuntime(foregroundActive: Boolean? = null, wakeLockHeld: Boolean? = null) {
        _wake.value = _wake.value.copy(
            foregroundActive = foregroundActive ?: _wake.value.foregroundActive,
            wakeLockHeld = wakeLockHeld ?: _wake.value.wakeLockHeld,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun updateOrbRuntime(foregroundActive: Boolean? = null) {
        _orb.value = _orb.value.copy(
            foregroundActive = foregroundActive ?: _orb.value.foregroundActive,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun recordWakeError(message: String) = updateWake(ServiceCommand.ERROR, "Recoverable error", message)

    fun recordOrbError(message: String) = updateOrb(ServiceCommand.ERROR, "Recoverable error", message)
}
