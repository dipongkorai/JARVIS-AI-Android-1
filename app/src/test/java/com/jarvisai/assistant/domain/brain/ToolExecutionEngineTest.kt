package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class ToolExecutionEngineTest {
    @Test fun echo_tool_returns_input_as_output() {
        val result = ToolExecutionEngine().execute(EchoTool(), "hello")
        assertTrue(result is ToolResult.Succeeded)
        assertEquals("hello", (result as ToolResult.Succeeded).output)
    }

    @Test fun intent_parse_tool_parses_allowlisted_intent() {
        val result = ToolExecutionEngine().execute(IntentParseTool(), "increase volume")
        assertTrue(result is ToolResult.Succeeded)
    }
}
