package com.jarvisai.assistant.domain.brain

data class ReflectionRecord(
    val action: String,
    val expected: String,
    val observed: String,
    val text: String
)

object SelfReflectionEngine {
    /** Compares expected vs observed and produces a factual statement; it does not claim self-awareness. */
    fun reflect(action: String, expected: String, observed: String): ReflectionRecord {
        val text = if (expected == observed) {
            "Action '$action' matched the expectation."
        } else {
            "Action '$action' did not match: expected '$expected' but observed '$observed'."
        }
        return ReflectionRecord(action, expected, observed, text)
    }
}
