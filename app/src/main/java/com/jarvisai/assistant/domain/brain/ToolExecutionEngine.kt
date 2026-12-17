package com.jarvisai.assistant.domain.brain

import com.jarvisai.assistant.domain.IntentParser

sealed interface ToolResult {
    data class Succeeded(val output: String) : ToolResult
    data class Failed(val error: String) : ToolResult
    data object NeedsConfirmation(val request: String) : ToolResult
    data class Unsupported(val reason: String) : ToolResult
}

interface Tool {
    val name: String
    fun execute(input: String): ToolResult
}

class EchoTool : Tool {
    override val name: String = "echo"
    override fun execute(input: String): ToolResult = ToolResult.Succeeded(input)
}

class IntentParseTool : Tool {
    override val name: String = "intentParse"
    override fun execute(input: String): ToolResult = try {
        val intent = IntentParser.parse(input)
        ToolResult.Succeeded(intent::class.simpleName ?: "None")
    } catch (e: Exception) {
        ToolResult.Failed(e.message ?: "parse error")
    }
}

class ToolExecutionEngine {
    fun execute(tool: Tool, input: String): ToolResult = tool.execute(input)
}
