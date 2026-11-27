package com.jarvisai.assistant.ui.components

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single source of truth for the holographic orb visuals. The in-app Compose orb and the
 * floating overlay both observe this bus, so they can never disagree about the current state.
 */
enum class OrbVisualState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR,
    STOPPED
}

object OrbStateBus {
    private val _state = MutableStateFlow(OrbVisualState.IDLE)
    val state: StateFlow<OrbVisualState> = _state.asStateFlow()

    private val _lowPower = MutableStateFlow(false)
    val lowPower: StateFlow<Boolean> = _lowPower.asStateFlow()

    private val _waveform = MutableStateFlow(0f)
    val waveform: StateFlow<Float> = _waveform.asStateFlow()

    fun setState(state: OrbVisualState) {
        _state.value = state
        if (state != OrbVisualState.LISTENING && state != OrbVisualState.SPEAKING) {
            _waveform.value = 0f
        }
    }

    fun setWaveform(level: Float) {
        _waveform.value = level.coerceIn(0f, 1f)
    }

    fun setLowPower(enabled: Boolean) {
        _lowPower.value = enabled
    }
}
