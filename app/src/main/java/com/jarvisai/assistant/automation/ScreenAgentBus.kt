package com.jarvisai.assistant.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide screen-agent task state (S16.9), so the floating orb can show
 * the same real state as the in-app Screen Vision screen without a ViewModel.
 */
/** Controls the real task runner from surfaces without a ViewModel (floating orb). */
interface ScreenTaskController {
    fun pause()
    fun resume()
    fun cancel()
}

object ScreenAgentBus {

    private val _task = MutableStateFlow<TaskRunResult?>(null)
    val task: StateFlow<TaskRunResult?> = _task.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _controller = MutableStateFlow<ScreenTaskController?>(null)
    val controller: StateFlow<ScreenTaskController?> = _controller.asStateFlow()

    fun registerController(controller: ScreenTaskController?) {
        _controller.value = controller
    }

    fun update(result: TaskRunResult?, running: Boolean) {
        _task.value = result
        _running.value = running
    }

    fun clear() {
        _task.value = null
        _running.value = false
    }
}
