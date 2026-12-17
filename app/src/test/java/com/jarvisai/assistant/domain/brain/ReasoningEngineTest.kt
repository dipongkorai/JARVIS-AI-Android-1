package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class ReasoningEngineTest {
    @Test fun decompose_splits_on_and() {
        val steps = ReasoningEngine.decompose("Plan the work and test it")
        assertEquals(2, steps.size)
        assertEquals("Plan the work", steps[0].description)
        assertEquals("test it", steps[1].description)
    }

    @Test fun decompose_caps_at_maxSteps() {
        val steps = ReasoningEngine.decompose("a, b, c, d, e, f", maxSteps = 3)
        assertEquals(3, steps.size)
    }

    @Test fun decompose_empty_returns_no_steps() {
        assertEquals(0, ReasoningEngine.decompose("").size)
    }
}
