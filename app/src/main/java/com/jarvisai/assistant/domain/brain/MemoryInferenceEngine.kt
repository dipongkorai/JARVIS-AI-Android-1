package com.jarvisai.assistant.domain.brain

/**
 * A possible personal fact inferred from a user message. It is never persisted automatically;
 * the UI must ask the user for confirmation before saving it as a durable memory fact.
 */
data class MemoryCandidate(
    val key: String,
    val value: String,
    val source: String = SOURCE_CONVERSATION,
    val confidence: Double,
    val inferredAt: Long
) {
    companion object {
        const val SOURCE_CONVERSATION = "conversation inference"
    }
}

/**
 * Conservative, rule-based extraction of explicitly stated personal facts.
 *
 * Only first-person statements are matched (English, Bengali, Hindi). Anything else returns an
 * empty list so the app never turns speculation into a memory proposal.
 */
object MemoryInferenceEngine {
    private data class Rule(val key: String, val regex: Regex, val confidence: Double)

    private val RULES: List<Rule> = listOf(
        Rule(
            "Name",
            Regex("""(?i)\bmy name is\s+([\p{L}\p{M}][\p{L}\p{M}'-]{1,30})"""),
            0.9
        ),
        Rule(
            "Name",
            Regex("""আমার নাম\s+([\p{L}\p{M}]+(?:\s+[\p{L}\p{M}]+)?)"""),
            0.9
        ),
        Rule(
            "Name",
            Regex("""मेरा नाम\s+([\p{L}\p{M}]+(?:\s+[\p{L}\p{M}]+)??)(?:\s+है|$)"""),
            0.9
        ),
        Rule(
            "Preference",
            Regex("""(?i)\bi\s+(?:really\s+)?(?:like|prefer|love)\s+([\p{L}\p{M}\p{N}][\p{L}\p{M}\p{N} .,'-]{1,60})"""),
            0.75
        ),
        Rule(
            "Preference",
            Regex("""আমি\s+([^।.!?]{2,50}?)\s+পছন্দ করি"""),
            0.75
        ),
        Rule(
            "Preference",
            Regex("""मुझे\s+([^।.!?]{2,50}?)\s+पसंद (?:है|हैं)"""),
            0.75
        ),
        Rule(
            "Location",
            Regex("""(?i)\bi live in\s+([\p{L}\p{M}][\p{L}\p{M} .,'-]{1,40})"""),
            0.8
        ),
        Rule(
            "Profession",
            Regex("""(?i)\bi work as\s+([\p{L}\p{M}][\p{L}\p{M} .,'-]{1,40})"""),
            0.8
        )
    )

    private const val MAX_VALUE_LENGTH = 80
    private const val MAX_CANDIDATES = 3

    fun inferCandidates(message: String, now: Long): List<MemoryCandidate> {
        if (message.isBlank()) return emptyList()
        val results = LinkedHashMap<String, MemoryCandidate>()
        for (rule in RULES) {
            val match = rule.regex.find(message) ?: continue
            val value = clean(match.groupValues.getOrNull(1).orEmpty())
            if (value.isEmpty()) continue
            val dedupeKey = "${rule.key.lowercase()}:${value.lowercase()}"
            if (dedupeKey !in results) {
                results[dedupeKey] = MemoryCandidate(
                    key = rule.key,
                    value = value,
                    confidence = rule.confidence,
                    inferredAt = now
                )
            }
            if (results.size >= MAX_CANDIDATES) break
        }
        return results.values.toList()
    }

    private fun clean(raw: String): String =
        raw.trim()
            .trimEnd('.', '!', '?', ',', ';', ':', '।', ' ')
            .replace(Regex("\\s+"), " ")
            .take(MAX_VALUE_LENGTH)
}
