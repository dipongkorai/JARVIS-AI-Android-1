package com.jarvisai.assistant.domain.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryInferenceEngineTest {
    @Test fun extracts_english_name_and_preference() {
        val candidates = MemoryInferenceEngine.inferCandidates(
            "Hi, my name is Dipongkor. I prefer Bengali replies.",
            100
        )
        val name = candidates.firstOrNull { it.key == "Name" }
        assertNotNull(name)
        assertEquals("Dipongkor", name!!.value)
        assertEquals(MemoryCandidate.SOURCE_CONVERSATION, name.source)
        assertTrue(name.confidence > 0.0)

        val preference = candidates.firstOrNull { it.key == "Preference" }
        assertNotNull(preference)
        assertEquals("Bengali replies", preference!!.value)
        assertEquals(100, candidates.first().inferredAt)
    }

    @Test fun extracts_bengali_name() {
        val candidates = MemoryInferenceEngine.inferCandidates("আমার নাম দিপঙ্কর", 5)
        assertEquals(listOf("Name"), candidates.map { it.key })
        assertEquals("দিপঙ্কর", candidates.single().value)
    }

    @Test fun extracts_hindi_name_and_preference() {
        val name = MemoryInferenceEngine.inferCandidates("मेरा नाम दिपोंकोर है", 7)
        assertEquals("Name", name.first().key)
        assertEquals("दिपोंकोर", name.first().value)

        val preference = MemoryInferenceEngine.inferCandidates("मुझे चाय पसंद है", 7)
        assertEquals("Preference", preference.first().key)
        assertEquals("चाय", preference.first().value)
    }

    @Test fun extracts_location_and_profession() {
        val location = MemoryInferenceEngine.inferCandidates("I live in Dhaka.", 1)
            .first { it.key == "Location" }
        assertEquals("Dhaka", location.value)

        val profession = MemoryInferenceEngine.inferCandidates("I work as a software engineer.", 1)
            .first { it.key == "Profession" }
        assertEquals("a software engineer", profession.value)
    }

    @Test fun ignores_non_personal_and_blank_messages() {
        assertTrue(MemoryInferenceEngine.inferCandidates("The weather is nice today.", 1).isEmpty())
        assertTrue(MemoryInferenceEngine.inferCandidates("", 1).isEmpty())
        assertTrue(MemoryInferenceEngine.inferCandidates("   ", 1).isEmpty())
    }
}
