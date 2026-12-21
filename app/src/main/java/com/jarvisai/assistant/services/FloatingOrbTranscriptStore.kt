package com.jarvisai.assistant.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FloatingOrbTranscript(
    val userText: String = "",
    val assistantText: String = "",
    val updatedAtMillis: Long = 0L
)

object FloatingOrbTranscriptStore {
    private val _state = MutableStateFlow(FloatingOrbTranscript())
    val state: StateFlow<FloatingOrbTranscript> = _state.asStateFlow()

    fun setUserText(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        _state.value = _state.value.copy(userText = t, updatedAtMillis = System.currentTimeMillis())
    }

    fun setAssistantText(text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        _state.value = _state.value.copy(assistantText = t, updatedAtMillis = System.currentTimeMillis())
    }

    fun clear() {
        _state.value = FloatingOrbTranscript()
    }
}
