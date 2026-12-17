package com.jarvisai.assistant.domain.brain

/** The observable context that downstream decisions can reason about. */
data class ContextSnapshot(
    val facts: List<String> = emptyList(),
    val recentMessages: List<String> = emptyList(),
    val visionCues: List<String> = emptyList(),
    val activeScreen: String? = null
)

object ContextAwarenessEngine {
    fun fromFacts(facts: List<String>): ContextSnapshot = ContextSnapshot(facts = facts.toList())

    /** Builds a deterministic, human-readable summary of the snapshot. */
    fun summarize(snapshot: ContextSnapshot, languageCode: String = "en"): String {
        val lines = mutableListOf<String>()
        if (snapshot.facts.isNotEmpty()) lines.add("Stored facts: " + snapshot.facts.joinToString("; "))
        if (snapshot.recentMessages.isNotEmpty()) lines.add("Recent messages: " + snapshot.recentMessages.joinToString("; "))
        if (snapshot.visionCues.isNotEmpty()) lines.add("Vision cues: " + snapshot.visionCues.joinToString("; "))
        if (snapshot.activeScreen != null) lines.add("Current screen: " + snapshot.activeScreen)
        return if (lines.isEmpty()) "No context available." else lines.joinToString(" | ")
    }
}
