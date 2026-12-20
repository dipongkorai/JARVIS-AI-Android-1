package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenAgentBus
import com.jarvisai.assistant.automation.ScreenTaskController
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenAgentBusTest {

    private class FakeController : ScreenTaskController {
        val calls = mutableListOf<String>()
        override fun pause() { calls += "pause" }
        override fun resume() { calls += "resume" }
        override fun cancel() { calls += "cancel" }
    }

    @After
    fun tearDown() {
        ScreenAgentBus.registerController(null)
        ScreenAgentBus.clear()
    }

    @Test
    fun registeredControllerReceivesRealActions() {
        val fake = FakeController()
        ScreenAgentBus.registerController(fake)
        ScreenAgentBus.controller.value?.pause()
        ScreenAgentBus.controller.value?.resume()
        ScreenAgentBus.controller.value?.cancel()
        assertEquals(listOf("pause", "resume", "cancel"), fake.calls)
    }

    @Test
    fun controllerCanBeUnregistered() {
        ScreenAgentBus.registerController(FakeController())
        ScreenAgentBus.registerController(null)
        assertEquals(null, ScreenAgentBus.controller.value)
    }
}
