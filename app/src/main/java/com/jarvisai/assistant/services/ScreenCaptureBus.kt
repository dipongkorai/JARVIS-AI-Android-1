package com.jarvisai.assistant.services

import com.jarvisai.assistant.automation.ScreenCaptureState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-local state of the user-approved screen observation session (S16.1).
 * Only recognized text is kept; screen bitmaps are never retained.
 */
object ScreenCaptureBus {

    private val _state = MutableStateFlow(ScreenCaptureState.IDLE)
    val state: StateFlow<ScreenCaptureState> = _state.asStateFlow()

    private val _latestText = MutableStateFlow("")
    val latestText: StateFlow<String> = _latestText.asStateFlow()

    private val _protectedScreen = MutableStateFlow(false)
    val protectedScreen: StateFlow<Boolean> = _protectedScreen.asStateFlow()

    private val _lastFrameAtMillis = MutableStateFlow(0L)
    val lastFrameAtMillis: StateFlow<Long> = _lastFrameAtMillis.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun setState(value: ScreenCaptureState) {
        _state.value = value
    }

    fun onRecognizedText(text: String) {
        _latestText.value = text.take(4_000)
        _lastFrameAtMillis.value = System.currentTimeMillis()
    }

    fun setProtectedScreen(value: Boolean) {
        _protectedScreen.value = value
    }

    fun setError(message: String?) {
        _error.value = message
    }

    fun clearRecognizedText() {
        _latestText.value = ""
        _lastFrameAtMillis.value = 0L
    }

    fun reset() {
        _state.value = ScreenCaptureState.IDLE
        _latestText.value = ""
        _protectedScreen.value = false
        _lastFrameAtMillis.value = 0L
        _error.value = null
    }
}
