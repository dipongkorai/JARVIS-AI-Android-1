package com.jarvisai.assistant.domain.brain

data class PersonalityProfile(
    val name: String,
    val responseLengthPolicy: String,
    val tone: String,
    val emotionTonePreference: String = "neutral",
    val languageCode: String = "en-US"
)

object PersonalityEngine {
    val LENGTH_POLICIES = listOf("short", "medium", "long")
    val TONES = listOf("neutral", "warm", "formal", "concise")
    val EMOTION_TONE_PREFERENCES = listOf("neutral", "calm", "supportive", "energetic")

    const val DEFAULT_NAME = "JARVIS"
    const val DEFAULT_LENGTH_POLICY = "medium"
    const val DEFAULT_TONE = "warm"
    const val DEFAULT_EMOTION_TONE_PREFERENCE = "neutral"

    fun defaultProfile(languageCode: String = "en-US"): PersonalityProfile =
        PersonalityProfile(
            name = DEFAULT_NAME,
            responseLengthPolicy = DEFAULT_LENGTH_POLICY,
            tone = DEFAULT_TONE,
            emotionTonePreference = DEFAULT_EMOTION_TONE_PREFERENCE,
            languageCode = languageCode
        )

    fun normalizeLengthPolicy(value: String?): String =
        value?.trim()?.lowercase()?.takeIf { it in LENGTH_POLICIES } ?: DEFAULT_LENGTH_POLICY

    fun normalizeTone(value: String?): String =
        value?.trim()?.lowercase()?.takeIf { it in TONES } ?: DEFAULT_TONE

    fun normalizeEmotionTonePreference(value: String?): String =
        value?.trim()?.lowercase()?.takeIf { it in EMOTION_TONE_PREFERENCES } ?: DEFAULT_EMOTION_TONE_PREFERENCE

    fun maxResponseLength(profile: PersonalityProfile): Int = when (profile.responseLengthPolicy) {
        "short" -> 80
        "medium" -> 200
        else -> 400
    }

    /**
     * Applies only explicit user choices. Null or unknown values leave the current field unchanged,
     * so the profile never adapts from implicit inference.
     */
    fun applyExplicitPreference(
        profile: PersonalityProfile,
        responseLengthPolicy: String? = null,
        tone: String? = null,
        emotionTonePreference: String? = null
    ): PersonalityProfile {
        val newLength = responseLengthPolicy?.trim()?.lowercase()?.takeIf { it in LENGTH_POLICIES }
        val newTone = tone?.trim()?.lowercase()?.takeIf { it in TONES }
        val newEmotion = emotionTonePreference?.trim()?.lowercase()?.takeIf { it in EMOTION_TONE_PREFERENCES }
        return profile.copy(
            responseLengthPolicy = newLength ?: profile.responseLengthPolicy,
            tone = newTone ?: profile.tone,
            emotionTonePreference = newEmotion ?: profile.emotionTonePreference
        )
    }

    fun instruction(profile: PersonalityProfile, languageCode: String = profile.languageCode): String {
        val base = "Persona: respond in a ${profile.tone} tone, at most ${maxResponseLength(profile)} characters, addressing the user respectfully."
        val style = " User-selected style preference: ${profile.emotionTonePreference}. This is a style preference only; never claim real emotions or consciousness."
        val language = when {
            languageCode.startsWith("bn", ignoreCase = true) ->
                " Reply naturally in the language the user uses (Bangla supported)."
            languageCode.startsWith("hi", ignoreCase = true) ->
                " Reply naturally in the language the user uses (Hindi supported)."
            else ->
                " Reply naturally in the language the user uses (English supported)."
        }
        return base + style + language
    }
}
