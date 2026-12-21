package com.jarvisai.assistant.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One privacy-safe lifecycle event. Never contains speech, screen text or contact data. */
data class LifecycleEntry(
    val timestampMillis: Long,
    val component: String,
    val event: String,
    val isError: Boolean = false
)

/**
 * Process-wide ring buffer of lifecycle events for background-runtime debugging.
 *
 * Only short, developer-written event names are stored (e.g. "ON_STOP",
 * "startForeground(microphone)"). Callers must never pass user content.
 */
object LifecycleDiagnostics {

    const val MAX_ENTRIES = 100

    private val _entries = MutableStateFlow<List<LifecycleEntry>>(emptyList())
    val entries: StateFlow<List<LifecycleEntry>> = _entries.asStateFlow()

    private val _lastError = MutableStateFlow<LifecycleEntry?>(null)
    val lastError: StateFlow<LifecycleEntry?> = _lastError.asStateFlow()

    fun record(
        component: String,
        event: String,
        isError: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val entry = LifecycleEntry(
            timestampMillis = nowMillis,
            component = component.take(40),
            event = event.take(160),
            isError = isError
        )
        synchronized(this) {
            _entries.value = (_entries.value + entry).takeLast(MAX_ENTRIES)
        }
        if (isError) _lastError.value = entry
    }

    fun clear() {
        synchronized(this) {
            _entries.value = emptyList()
            _lastError.value = null
        }
    }
}
