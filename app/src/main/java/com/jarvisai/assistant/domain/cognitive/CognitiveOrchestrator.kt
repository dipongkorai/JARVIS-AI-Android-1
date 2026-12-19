package com.jarvisai.assistant.domain.cognitive

import com.jarvisai.assistant.domain.CognitiveBrain

/**
 * Concise self-monitoring snapshot for diagnostics. It exposes mode and
 * counts only — never private reasoning traces or raw user content.
 */
data class CognitiveHealthSnapshot(
    val mode: IntelligenceMode,
    val localModelAvailable: Boolean,
    val memoryItemCount: Int,
    val noteItemCount: Int,
    val lastTurnAtMillis: Long,
    val turnCount: Int = 0
)

/** Meaningful turn outcomes recorded without storing raw prompts or replies. */
enum class TurnOutcomeKind {
    STREAMED_REPLY,
    FALLBACK_REPLY,
    AUTOMATION,
    SKILL,
    CLARIFICATION,
    RESEARCH,
    CANCELLED,
    INTERRUPTED,
    PROVIDER_FAILURE
}

data class TurnOutcome(
    val kind: TurnOutcomeKind,
    val languageCode: String,
    val atMillis: Long
)

/**
 * Central cognitive orchestrator facade. It coordinates the existing
 * [CognitiveBrain] routing with multi-turn conversation state and local
 * knowledge retrieval. Cloud streaming, cancellation and retries remain in
 * the existing ChatViewModel/stream job; this orchestrator never simulates
 * provider work and never fabricates intelligence — offline answers are
 * built only from the existing offline message, real saved items, and
 * follow-up questions derived from the user's own answers.
 */
class CognitiveOrchestrator(
    val brain: CognitiveBrain = CognitiveBrain()
) {
    val conversationEngine: ConversationEngine = ConversationEngine()

    private var observedTurns: Int = 0
    private val outcomeLock = Any()
    private val outcomes = ArrayDeque<TurnOutcome>()
    private var restoredConversationId: Long? = null

    /** Number of real user turns observed/restored, never a count of facts. */
    fun turnCount(): Int = observedTurns

    fun restoreTurnCount(count: Int) {
        observedTurns = count.coerceAtLeast(0)
    }

    fun observeUserTurn(text: String) {
        if (text.isNotBlank()) observedTurns++
        conversationEngine.observeUserTurn(text)
    }

    fun observeAssistantReply(text: String) {
        conversationEngine.observeAssistantTurn(text)
    }

    /** Records a meaningful turn outcome without any raw conversation content. */
    fun recordTurnOutcome(
        kind: TurnOutcomeKind,
        languageCode: String = "",
        atMillis: Long = System.currentTimeMillis()
    ) {
        val safeCode = languageCode.take(16)
        synchronized(outcomeLock) {
            if (outcomes.size >= MAX_RECORDED_OUTCOMES) outcomes.removeFirst()
            outcomes.addLast(TurnOutcome(kind = kind, languageCode = safeCode, atMillis = atMillis))
        }
    }

    fun recentTurnOutcomes(): List<TurnOutcome> = synchronized(outcomeLock) { outcomes.toList() }

    fun turnOutcomeCount(kind: TurnOutcomeKind): Int =
        synchronized(outcomeLock) { outcomes.count { it.kind == kind } }

    fun outcomeSummary(): Map<TurnOutcomeKind, Int> = synchronized(outcomeLock) {
        outcomes.groupingBy { it.kind }.eachCount()
    }

    /**
     * Restores recent conversation context from persisted Room history for the
     * given conversation. Only the bounded in-memory view is populated; it
     * never writes messages back, so restored history is not duplicated.
     */
    fun restoreRecentConversation(
        conversationId: Long,
        messages: List<Pair<String, String>>
    ) {
        if (restoredConversationId == conversationId) return
        val normalized = messages.filter { it.second.isNotBlank() }
        if (normalized.isEmpty()) return
        val userTurns = normalized.filter { it.first == "user" }.map { it.second }
        val lastAssistant = normalized.lastOrNull { it.first == "assistant" }?.second.orEmpty()
        conversationEngine.restoreRecentContext(userTurns, lastAssistant)
        restoredConversationId = conversationId
        if (observedTurns == 0) observedTurns = userTurns.size
    }

    fun restoredConversationId(): Long? = restoredConversationId

    /**
     * Enriches the existing offline reply with (1) real saved items that match
     * the user's words, attributed by source, and (2) the next contextual
     * follow-up question when the conversation engine has one. Returns the
     * base message unchanged when neither applies.
     */
    fun enrichOfflineReply(
        baseMessage: String,
        userText: String,
        languageCode: String,
        knowledgeItems: List<LocalKnowledgeItem>,
        nowMillis: Long
    ): String {
        val parts = mutableListOf(baseMessage)
        val hits = KnowledgeRetrievalEngine.search(userText, knowledgeItems, nowMillis)
        if (hits.isNotEmpty()) {
            val header = when {
                languageCode.startsWith("bn", ignoreCase = true) -> "সংরক্ষিত তথ্যে মিলেছে:"
                languageCode.startsWith("hi", ignoreCase = true) -> "सहेजी गई जानकारी में मिला:"
                else -> "Found in your saved items:"
            }
            val lines = hits.joinToString("\n") { hit ->
                "• ${hit.item.title} (${hit.item.source})"
            }
            parts += "$header\n$lines"
        }
        val followUp = conversationEngine.nextFollowUp(languageCode)
            ?: conversationEngine.clarificationQuestion(languageCode)
        if (followUp != null && followUp !in baseMessage) {
            parts += followUp
        }
        return parts.joinToString("\n\n")
    }

    fun healthSnapshot(
        mode: IntelligenceMode,
        localAvailable: Boolean,
        memoryItemCount: Int,
        noteItemCount: Int,
        lastTurnAtMillis: Long
    ): CognitiveHealthSnapshot = CognitiveHealthSnapshot(
        mode = mode,
        localModelAvailable = localAvailable,
        memoryItemCount = memoryItemCount,
        noteItemCount = noteItemCount,
        lastTurnAtMillis = lastTurnAtMillis,
        turnCount = observedTurns
    )

    private companion object {
        const val MAX_RECORDED_OUTCOMES = 100
    }
}
