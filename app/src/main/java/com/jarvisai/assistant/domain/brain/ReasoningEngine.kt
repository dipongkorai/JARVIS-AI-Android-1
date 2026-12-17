package com.jarvisai.assistant.domain.brain

/** A single step in a reasoning decomposition. */
data class ReasoningStep(
    val id: Int,
    val description: String,
    val dependencies: List<Int> = emptyList()
)

object ReasoningEngine {
    /**
     * Decomposes a goal into explicit steps. Separators: comma, semicolon, "and", "then".
     * The result is capped at [maxSteps]; extra parts are ignored (bounded reasoning).
     */
    fun decompose(goal: String, maxSteps: Int = 5): List<ReasoningStep> {
        if (maxSteps <= 0) return emptyList()
        val parts = goal.split(Regex("\\s*(?:,|;|\\band\\b|\\bthen\\b)\\s*"), limit = maxSteps + 1)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return parts.take(maxSteps).mapIndexed { index, description -> ReasoningStep(index + 1, description) }
    }
}
