package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class SelfReflectionEngineTest {
    @Test fun matching_expectation() {
        val record = SelfReflectionEngine.reflect("save note", "saved", "saved")
        assertTrue(record.text.contains("matched"))
    }

    @Test fun mismatched_expectation() {
        val record = SelfReflectionEngine.reflect("save note", "saved", "failed")
        assertTrue(record.text.contains("did not match"))
    }
}
