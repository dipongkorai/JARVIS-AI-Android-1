package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class DecisionEngineTest {
    @Test fun picks_highest_score() {
        val options = listOf(
            DecisionOption("offline", { ctx -> 1.0 }, "offline works"),
            DecisionOption("online", { ctx -> 5.0 }, "online works")
        )
        val decision = DecisionEngine.decide(options, ContextAwarenessEngine.fromFacts(listOf("fact")))
        assertEquals("online", decision.optionId)
    }

    @Test fun throws_on_empty_options() {
        try {
            DecisionEngine.decide(emptyList(), ContextSnapshot())
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
        }
    }
}
