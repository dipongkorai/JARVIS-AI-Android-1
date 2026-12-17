package com.jarvisai.assistant.domain.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class ContextAwarenessEngineTest {
    @Test fun summarize_combines_parts() {
        val snapshot = ContextAwarenessEngine.fromFacts(listOf("User prefers Bengali"))
        val text = ContextAwarenessEngine.summarize(snapshot)
        assertEquals("Stored facts: User prefers Bengali", text)
    }

    @Test fun summarize_empty_says_no_context() {
        assertEquals("No context available.", ContextAwarenessEngine.summarize(ContextSnapshot()))
    }
}
