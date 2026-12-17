package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class PersonalityEngineTest {
    @Test fun max_response_length_follows_policy() {
        val short = PersonalityEngine.maxResponseLength(PersonalityProfile("Jarvis", "short", "warm"))
        val medium = PersonalityEngine.maxResponseLength(PersonalityProfile("Jarvis", "medium", "warm"))
        val long = PersonalityEngine.maxResponseLength(PersonalityProfile("Jarvis", "long", "warm"))
        assertEquals(80, short)
        assertEquals(200, medium)
        assertEquals(400, long)
    }

    @Test fun instruction_mentions_policy() {
        val text = PersonalityEngine.instruction(PersonalityProfile("Jarvis", "short", "warm"))
        assertTrue(text.contains("warm"))
        assertTrue(text.contains("80 characters"))
    }
}
