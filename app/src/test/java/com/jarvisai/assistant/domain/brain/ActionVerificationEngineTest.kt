package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class ActionVerificationEngineTest {
    @Test fun verifies_success() {
        val execution = ActionExecution("echo", ToolResult.Succeeded("ok"))
        assertTrue(ActionVerificationEngine().verify("echo", execution))
    }

    @Test fun rejects_failure() {
        val execution = ActionExecution("echo", ToolResult.Failed("boom"))
        assertEquals(false, ActionVerificationEngine().verify("echo", execution))
    }
}
