package com.jarvisai.assistant.domain.brain

data class DecisionOption(
    val id: String,
    val score: (ContextSnapshot) -> Double,
    val rationale: String
)

data class Decision(
    val optionId: String,
    val rationale: String
)

object DecisionEngine {
    /** Picks the option with the highest score for the given context. */
    fun decide(options: List<DecisionOption>, context: ContextSnapshot): Decision {
        val best = options.maxByOrNull { it.score(context) }
            ?: throw IllegalArgumentException("decide requires at least one option")
        return Decision(best.id, best.rationale)
    }
}
