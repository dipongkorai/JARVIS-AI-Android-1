package com.jarvisai.assistant.domain.brain

data class PersonalityProfile(
    val name: String,
    val responseLengthPolicy: String,
    val tone: String
)

object PersonalityEngine {
    fun maxResponseLength(profile: PersonalityProfile): Int = when (profile.responseLengthPolicy) {
        "short" -> 80
        "medium" -> 200
        else -> 400
    }

    fun instruction(profile: PersonalityProfile): String =
        "Persona: respond in a ${profile.tone} tone, at most ${maxResponseLength(profile)} characters, addressing the user respectfully."
}
