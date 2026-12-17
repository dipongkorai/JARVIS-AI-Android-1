package com.jarvisai.assistant.security

import com.jarvisai.assistant.domain.PersonalizationDefaults
import com.jarvisai.assistant.domain.PersonalizationSettings
import com.jarvisai.assistant.domain.brain.PersonalityEngine
import com.jarvisai.assistant.domain.brain.PersonalityProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keystore-backed personalization storage. Reuses the existing AES-256-GCM vault so the
 * preferred name, address toggle and explicit personality preferences are encrypted at rest
 * like the provider credentials.
 */
class PersonalizationStore(private val secretStore: SecretStore) {

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<PersonalizationSettings> = _settings.asStateFlow()

    private val _personality = MutableStateFlow(readPersonality())
    val personality: StateFlow<PersonalityProfile> = _personality.asStateFlow()

    fun current(): PersonalizationSettings = _settings.value

    fun currentPersonalityProfile(): PersonalityProfile = _personality.value

    fun setPreferredName(name: String) {
        val trimmed = name.trim()
        secretStore.writeSecret(
            SLOT_PREFERRED_NAME,
            if (trimmed.isEmpty()) EMPTY_NAME_SENTINEL else trimmed
        )
        refresh()
    }

    fun setAlwaysAddress(enabled: Boolean) {
        secretStore.writeSecret(SLOT_ALWAYS_ADDRESS, enabled.toString())
        refresh()
    }

    /** Explicit user choice only; unknown values fall back to the documented default. */
    fun setResponseLengthPolicy(policy: String) {
        secretStore.writeSecret(SLOT_PERSONALITY_LENGTH, PersonalityEngine.normalizeLengthPolicy(policy))
        refreshPersonality()
    }

    /** Explicit user choice only; unknown values fall back to the documented default. */
    fun setTone(tone: String) {
        secretStore.writeSecret(SLOT_PERSONALITY_TONE, PersonalityEngine.normalizeTone(tone))
        refreshPersonality()
    }

    /** Explicit style preference only; JARVIS never infers emotions or changes this automatically. */
    fun setEmotionTonePreference(preference: String) {
        secretStore.writeSecret(
            SLOT_PERSONALITY_EMOTION_TONE,
            PersonalityEngine.normalizeEmotionTonePreference(preference)
        )
        refreshPersonality()
    }

    private fun read(): PersonalizationSettings {
        val storedName = secretStore.readSecret(SLOT_PREFERRED_NAME)
        val preferredName = when (storedName) {
            null -> PersonalizationDefaults.PREFERRED_NAME
            EMPTY_NAME_SENTINEL -> ""
            else -> storedName
        }
        val alwaysAddress = secretStore.readSecret(SLOT_ALWAYS_ADDRESS)
            ?.toBooleanStrictOrNull() ?: true
        return PersonalizationSettings(preferredName, alwaysAddress)
    }

    private fun readPersonality(): PersonalityProfile {
        val length = secretStore.readSecret(SLOT_PERSONALITY_LENGTH)
        val tone = secretStore.readSecret(SLOT_PERSONALITY_TONE)
        val emotionTone = secretStore.readSecret(SLOT_PERSONALITY_EMOTION_TONE)
        return PersonalityProfile(
            name = PersonalityEngine.DEFAULT_NAME,
            responseLengthPolicy = PersonalityEngine.normalizeLengthPolicy(length),
            tone = PersonalityEngine.normalizeTone(tone),
            emotionTonePreference = PersonalityEngine.normalizeEmotionTonePreference(emotionTone)
        )
    }

    private fun refresh() {
        _settings.value = read()
    }

    private fun refreshPersonality() {
        _personality.value = readPersonality()
    }

    companion object {
        private const val SLOT_PREFERRED_NAME = "personalization_preferred_name"
        private const val SLOT_ALWAYS_ADDRESS = "personalization_always_address"
        private const val SLOT_PERSONALITY_LENGTH = "personalization_personality_length"
        private const val SLOT_PERSONALITY_TONE = "personalization_personality_tone"
        private const val SLOT_PERSONALITY_EMOTION_TONE = "personalization_personality_emotion_tone"
        private const val EMPTY_NAME_SENTINEL = "jarvis.personalization.name.empty"
    }
}
