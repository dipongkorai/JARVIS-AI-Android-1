package com.jarvisai.assistant.automation

/** Resolution of one natural-language target against the current screen. */
sealed interface ScreenTargetResult {
    data class Unique(val element: ScreenElement) : ScreenTargetResult
    data class Ambiguous(val candidates: List<ScreenElement>) : ScreenTargetResult
    data object NotFound : ScreenTargetResult
    data class Blocked(val reason: String) : ScreenTargetResult
}

/**
 * Revalidates a target against a fresh screen snapshot before any interaction
 * (S16.4). Never picks the first of several matches and never targets
 * password/secure fields.
 */
object ScreenTargetResolver {

    fun resolve(snapshot: ScreenSnapshot, query: String, maxCandidates: Int = 5): ScreenTargetResult {
        val q = query.trim().lowercase()
        if (q.isBlank()) return ScreenTargetResult.NotFound

        val matches = snapshot.elements.filter { element ->
            val label = "${element.text} ${element.contentDescription} ${element.viewId}".lowercase()
            label.contains(q)
        }
        if (matches.isEmpty()) return ScreenTargetResult.NotFound
        if (matches.any { it.password }) {
            return ScreenTargetResult.Blocked("Target is a sensitive/password field and cannot be automated.")
        }
        return when (matches.size) {
            1 -> ScreenTargetResult.Unique(matches.first())
            else -> ScreenTargetResult.Ambiguous(matches.take(maxCandidates))
        }
    }

    /** True when the screen changed after an action (weak but honest verification signal). */
    fun changedSince(before: ScreenSnapshot, after: ScreenSnapshot): Boolean {
        if (before.packageName != after.packageName) return true
        val beforeLabels = before.elements.map { it.label }.filter { it.isNotBlank() }
        val afterLabels = after.elements.map { it.label }.filter { it.isNotBlank() }
        return beforeLabels != afterLabels
    }
}
