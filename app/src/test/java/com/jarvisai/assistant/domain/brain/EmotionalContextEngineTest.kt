package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class EmotionalContextEngineTest {
    @Test fun null_without_feedback() {
        assertNull(EmotionalContextEngine.fromFeedback(null))
        assertNull(EmotionalContextEngine.fromFeedback("   "))
    }

    @Test fun from_feedback_returns_context() {
        val ctx = EmotionalContextEngine.fromFeedback("I feel happy today")!!
        assertEquals("user feedback", ctx.source)
        assertEquals(listOf("I feel happy today"), ctx.cues)
        assertEquals(1.0, ctx.confidence, 0.0001)
    }
}
