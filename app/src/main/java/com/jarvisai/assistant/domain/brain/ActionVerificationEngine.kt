package com.jarvisai.assistant.domain.brain

data class ActionExecution(
    val action: String,
    val result: ToolResult
)

interface ActionVerifier {
    fun verify(action: String, execution: ActionExecution): Boolean
}

object AlwaysTrueVerifier : ActionVerifier {
    override fun verify(action: String, execution: ActionExecution): Boolean =
        execution.result is ToolResult.Succeeded
}

class ActionVerificationEngine {
    fun verify(
        action: String,
        execution: ActionExecution,
        verifier: ActionVerifier = AlwaysTrueVerifier
    ): Boolean = verifier.verify(action, execution)
}
