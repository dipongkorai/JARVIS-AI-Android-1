package com.jarvisai.assistant.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide screen-agent task state (S16.9), so the floating orb can show
 * the same real state as the in-app Screen Vision screen without a ViewModel.
 */
object ScreenAgentBus {

    private val _task = MutableStateFlow<TaskRunResult?>(null)
    val task: StateFlow<TaskRunResult?> = _task.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    fun update(result: TaskRunResult?, running: Boolean) {
        _task.value = result
        _running.value = running
    }

    fun clear() {
        _task.value = null
        _running.value = false
    }
}
