package com.jarvisai.assistant.domain.brain

data class EmotionalContext(
    val source: String,
    val cues: List<String>,
    val confidence: Double
)

object EmotionalContextEngine {
    /**
     * Emotional context is derived only from explicit user feedback.
     * With no feedback there is no emotional context; this engine never infers emotions.
     */
    fun fromFeedback(feedback: String?): EmotionalContext? {
        if (feedback == null || feedback.isBlank()) return null
        return EmotionalContext("user feedback", listOf(feedback.trim()), 1.0)
    }
}
