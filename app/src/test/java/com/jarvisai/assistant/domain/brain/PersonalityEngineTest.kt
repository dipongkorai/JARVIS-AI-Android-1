package com.jarvisai.assistant.domain.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun explicit_preference_updates_only_requested_fields() {
        val base = PersonalityProfile("Jarvis", "medium", "warm")

        val formal = PersonalityEngine.applyExplicitPreference(base, tone = "formal")
        assertEquals("formal", formal.tone)
        assertEquals("medium", formal.responseLengthPolicy)
        assertEquals("neutral", formal.emotionTonePreference)

        val full = PersonalityEngine.applyExplicitPreference(
            base,
            responseLengthPolicy = "long",
            tone = "concise",
            emotionTonePreference = "calm"
        )
        assertEquals("long", full.responseLengthPolicy)
        assertEquals("concise", full.tone)
        assertEquals("calm", full.emotionTonePreference)
    }

    @Test fun invalid_preference_values_are_ignored() {
        val base = PersonalityProfile("Jarvis", "medium", "warm")
        val unchanged = PersonalityEngine.applyExplicitPreference(
            base,
            responseLengthPolicy = "huge",
            tone = "sarcastic",
            emotionTonePreference = "angry"
        )
        assertEquals(base, unchanged)
        assertFalse(PersonalityEngine.TONES.contains("sarcastic"))
    }

    @Test fun instruction_is_honest_and_language_aware() {
        val profile = PersonalityEngine.defaultProfile()
        val english = PersonalityEngine.instruction(profile, "en-US")
        assertTrue(english.contains("never claim real emotions or consciousness"))
        assertTrue(english.contains("English"))
        assertTrue(english.contains("200 characters"))

        val bangla = PersonalityEngine.instruction(profile, "bn-BD")
        assertTrue(bangla.contains("Bangla"))

        val hindi = PersonalityEngine.instruction(profile, "hi-IN")
        assertTrue(hindi.contains("Hindi"))
    }

    @Test fun normalizers_fall_back_to_defaults() {
        assertEquals("medium", PersonalityEngine.normalizeLengthPolicy(null))
        assertEquals("warm", PersonalityEngine.normalizeTone("unknown"))
        assertEquals("neutral", PersonalityEngine.normalizeEmotionTonePreference(""))
        assertEquals(
            PersonalityProfile("JARVIS", "medium", "warm", "neutral", "en-US"),
            PersonalityEngine.defaultProfile()
        )
    }
}
