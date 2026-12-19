package com.jarvisai.assistant

import com.jarvisai.assistant.domain.brain.BrainStateSnapshot
import com.jarvisai.assistant.domain.brain.InMemoryLongTermMemory
import com.jarvisai.assistant.domain.brain.MemoryCandidate
import com.jarvisai.assistant.domain.brain.MemoryConflict
import com.jarvisai.assistant.domain.brain.MemoryEligibility
import com.jarvisai.assistant.domain.brain.MemoryEngine
import com.jarvisai.assistant.domain.brain.MemoryFact
import com.jarvisai.assistant.domain.brain.MemoryQuery
import com.jarvisai.assistant.domain.brain.MemoryRetrieval
import com.jarvisai.assistant.domain.cognitive.BengaliIntelligence
import com.jarvisai.assistant.domain.cognitive.ClarificationEngine
import com.jarvisai.assistant.domain.cognitive.ClarificationResult
import com.jarvisai.assistant.domain.cognitive.CognitiveOrchestrator
import com.jarvisai.assistant.domain.cognitive.ConversationGoal
import com.jarvisai.assistant.domain.cognitive.PendingCommandKind
import com.jarvisai.assistant.domain.cognitive.TurnOutcomeKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * S12.3 pure contracts: shared memory eligibility, real-turn counting,
 * history-context restore without transcript replay, outcome recording and
 * script-aware Bengali clarification/follow-up under an English preference.
 */
class CognitiveIntelligenceS12Test {

    private fun fact(
        id: String,
        text: String,
        approved: Boolean = true,
        enabled: Boolean = true,
        expiresAt: Long? = null,
        timestamp: Long = 1_000L
    ) = MemoryFact(
        id = id,
        text = text,
        source = "manual",
        timestamp = timestamp,
        approved = approved,
        expiresAt = expiresAt,
        enabled = enabled
    )

    @Test
    fun memoryEligibilityRequiresApprovalEnabledAndUnexpired() {
        val now = 10_000L
        assertTrue(MemoryEligibility.isEligible(approved = true, enabled = true, expiresAt = null, nowMillis = now))
        assertTrue(MemoryEligibility.isEligible(approved = true, enabled = true, expiresAt = now + 1L, nowMillis = now))
        assertFalse(MemoryEligibility.isEligible(approved = false, enabled = true, expiresAt = null, nowMillis = now))
        assertFalse(MemoryEligibility.isEligible(approved = true, enabled = false, expiresAt = null, nowMillis = now))
        assertFalse(MemoryEligibility.isEligible(approved = true, enabled = true, expiresAt = now, nowMillis = now))
        assertFalse(MemoryEligibility.isEligible(approved = true, enabled = true, expiresAt = now - 1L, nowMillis = now))

        val active = fact("active", "Android project deadline Friday")
        val unapproved = fact("unapproved", "Android project unapproved", approved = false)
        val disabled = fact("disabled", "Android project disabled", enabled = false)
        val expired = fact("expired", "Android project expired", expiresAt = now - 1L)
        val facts = listOf(active, unapproved, disabled, expired)

        assertEquals(listOf("active"), MemoryEligibility.filterActive(facts, now).map { it.id })
        assertEquals(
            listOf("active"),
            MemoryRetrieval.rank(facts, MemoryQuery(text = "Android project", limit = 10), now).map { it.id }
        )
        listOf(unapproved, disabled, expired).forEach { ineligible ->
            assertFalse(MemoryRetrieval.isActive(ineligible, now))
        }
    }

    @Test
    fun sharedEligibilityAppliesToLongTermMemorySearchAndActiveList() {
        val now = 50_000L
        val memory = InMemoryLongTermMemory()
        memory.addFact(fact("active", "favorite editor is vim"))
        memory.addFact(fact("unapproved", "favorite editor is emacs", approved = false))
        memory.addFact(fact("disabled", "favorite editor is nano", enabled = false))
        memory.addFact(fact("expired", "favorite editor is ed", expiresAt = now - 1L))

        assertEquals(listOf("active"), memory.getActiveApprovedFacts(now).map { it.id })
        assertEquals(
            listOf("active"),
            memory.search(MemoryQuery(text = "favorite editor", limit = 10), now).map { it.id }
        )
    }

    @Test
    fun effectiveLanguageCodeHonorsDetectedScriptUnderEnglishPreference() {
        assertEquals("bn-BD", BengaliIntelligence.effectiveLanguageCode("en-US", "আমি একটা অ্যাপ বানাতে চাই"))
        assertEquals("bn-BD", BengaliIntelligence.effectiveLanguageCode("en-US", "ami একটা app বানাতে চাই"))
        assertEquals("en-US", BengaliIntelligence.effectiveLanguageCode("en-US", "I want to build an app"))
        assertEquals("hi-IN", BengaliIntelligence.effectiveLanguageCode("en-US", "मुझे एक ऐप बनाना है"))
        assertEquals("bn-BD", BengaliIntelligence.effectiveLanguageCode("bn-BD", "hello"))
    }

    @Test
    fun bengaliScriptUnderEnglishSettingGetsBengaliClarificationAndFollowUp() {
        val text = "আমাকে একটা message পাঠাও"
        val effective = BengaliIntelligence.effectiveLanguageCode("en-US", text)
        assertEquals("bn-BD", effective)

        val clarification = ClarificationEngine().start(PendingCommandKind.SMS, effective)
        assertTrue(clarification is ClarificationResult.NeedsSlot)
        val question = (clarification as ClarificationResult.NeedsSlot).question
        assertTrue("Expected Bengali clarification question, got: $question", question.contains("কাকে"))

        val orchestrator = CognitiveOrchestrator()
        val appRequest = "আমি একটা অ্যান্ড্রয়েড অ্যাপ বানাতে চাই"
        orchestrator.observeUserTurn(appRequest)
        val enriched = orchestrator.enrichOfflineReply(
            baseMessage = "You are offline.",
            userText = appRequest,
            languageCode = BengaliIntelligence.effectiveLanguageCode("en-US", appRequest),
            knowledgeItems = emptyList(),
            nowMillis = 1_000L
        )
        // Platform was already supplied ("অ্যান্ড্রয়েড"), so the next unfilled slot is focus.
        assertTrue("Expected Bengali focus follow-up, got: $enriched", enriched.contains("ডিজাইন"))
        assertTrue("Expected Bengali focus follow-up, got: $enriched", enriched.contains("কার্যকারিতা"))
        assertTrue(enriched.contains("You are offline."))

        val platformOrchestrator = CognitiveOrchestrator()
        val genericAppRequest = "আমি একটা অ্যাপ বানাতে চাই"
        platformOrchestrator.observeUserTurn(genericAppRequest)
        val platformFollowUp = platformOrchestrator.enrichOfflineReply(
            baseMessage = "You are offline.",
            userText = genericAppRequest,
            languageCode = BengaliIntelligence.effectiveLanguageCode("en-US", genericAppRequest),
            knowledgeItems = emptyList(),
            nowMillis = 1_000L
        )
        assertTrue("Expected Bengali platform follow-up, got: $platformFollowUp", platformFollowUp.contains("প্ল্যাটফর্ম"))
    }

    @Test
    fun turnCountCountsRealUserTurnsNotFacts() {
        val orchestrator = CognitiveOrchestrator()
        val first = "I want to create an Android application with functionality and login crash issues tomorrow"
        orchestrator.observeUserTurn(first)
        val facts = orchestrator.conversationEngine.snapshotFacts()
        assertTrue("Fixture should produce multiple facts", facts.size > 1)
        assertEquals(1, orchestrator.turnCount())
        assertTrue(orchestrator.turnCount() != facts.size)

        orchestrator.observeAssistantReply("Understood.")
        orchestrator.observeUserTurn("The functionality matters most")
        assertEquals(2, orchestrator.turnCount())

        val snapshot = BrainStateSnapshot(
            goal = orchestrator.conversationEngine.currentGoal()?.name,
            facts = orchestrator.conversationEngine.snapshotFacts(),
            turnCount = orchestrator.turnCount()
        )
        val decoded = BrainStateSnapshot.decode(snapshot.encode())
        assertNotNull(decoded)
        assertEquals(2, decoded!!.turnCount)
        assertEquals(ConversationGoal.CREATE_APP.name, decoded.goal)
    }

    @Test
    fun restoreRecentConversationRestoresBoundedContextWithoutTurnOverwriteOrWrites() {
        val history = listOf(
            "user" to "I want to create an Android app",
            "assistant" to "Which platform?",
            "user" to "Android",
            "assistant" to "Is the challenge design or functionality?",
            "user" to "functionality"
        )
        val orchestrator = CognitiveOrchestrator()
        orchestrator.restoreTurnCount(7)
        orchestrator.restoreRecentConversation(conversationId = 42L, messages = history)

        assertEquals(42L, orchestrator.restoredConversationId())
        assertEquals(7, orchestrator.turnCount())
        assertEquals(
            listOf("I want to create an Android app", "Android", "functionality"),
            orchestrator.conversationEngine.recentUserTurns()
        )
        assertEquals(2, orchestrator.conversationEngine.contextTurns().size)

        // Restoring the same conversation again is a no-op and cannot duplicate context.
        orchestrator.restoreRecentConversation(conversationId = 42L, messages = history + history)
        assertEquals(3, orchestrator.conversationEngine.recentUserTurns().size)

        // A fresh process with no snapshot counts restored real user turns.
        val fresh = CognitiveOrchestrator()
        fresh.restoreRecentConversation(conversationId = 9L, messages = history)
        assertEquals(3, fresh.turnCount())
        assertEquals(3, fresh.conversationEngine.recentUserTurns().size)
    }

    @Test
    fun healthSnapshotAndOutcomeSummaryExposeCountsOnly() {
        val orchestrator = CognitiveOrchestrator()
        orchestrator.observeUserTurn("hello")
        orchestrator.observeUserTurn("how are you")
        orchestrator.recordTurnOutcome(TurnOutcomeKind.STREAMED_REPLY, "en-US", 10L)
        orchestrator.recordTurnOutcome(TurnOutcomeKind.FALLBACK_REPLY, "bn-BD", 20L)
        orchestrator.recordTurnOutcome(TurnOutcomeKind.CANCELLED, "bn-BD", 30L)
        orchestrator.recordTurnOutcome(TurnOutcomeKind.INTERRUPTED, "en-US", 40L)
        orchestrator.recordTurnOutcome(TurnOutcomeKind.CANCELLED, "en-US", 50L)

        val snapshot = orchestrator.healthSnapshot(
            mode = com.jarvisai.assistant.domain.cognitive.IntelligenceMode.OFFLINE_RULES,
            localAvailable = false,
            memoryItemCount = 1,
            noteItemCount = 2,
            lastTurnAtMillis = 50L
        )
        assertEquals(2, snapshot.turnCount)
        assertEquals(2, orchestrator.turnOutcomeCount(TurnOutcomeKind.CANCELLED))
        assertEquals(1, orchestrator.turnOutcomeCount(TurnOutcomeKind.STREAMED_REPLY))
        assertEquals(5, orchestrator.recentTurnOutcomes().size)
        assertTrue(orchestrator.recentTurnOutcomes().all { it.languageCode.length <= 16 })

        val summary = orchestrator.outcomeSummary()
        assertEquals(2, summary[TurnOutcomeKind.CANCELLED])
        assertEquals(1, summary[TurnOutcomeKind.FALLBACK_REPLY])
        assertEquals(1, summary[TurnOutcomeKind.INTERRUPTED])
        assertEquals(1, summary[TurnOutcomeKind.STREAMED_REPLY])
    }

    @Test
    fun sensitiveMemoryAndConflictScreeningArePreserved() {
        val candidate = MemoryCandidate(
            key = "Password",
            value = "hunter2",
            confidence = 0.9,
            inferredAt = 100L
        )
        assertTrue(
            MemoryEngine.screenCandidates("my password is hunter2", listOf(candidate)).isEmpty()
        )
        assertEquals(
            listOf(candidate),
            MemoryEngine.screenCandidates("My preferred editor is vim", listOf(candidate))
        )
        val update = MemoryEngine.resolve("vim", "editor", "neovim")
        assertEquals(MemoryConflict.UPDATED, update.conflict)
        assertEquals("vim", update.replacedValue)
        assertTrue(update.shouldPersist)
        assertEquals(MemoryConflict.DUPLICATE, MemoryEngine.resolve("neovim", "editor", " neovim ").conflict)
    }
}
