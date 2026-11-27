package com.jarvisai.assistant.domain

/** Small, pure model for preferred-name addressing. No Android dependencies. */
data class PersonalizationSettings(
    val preferredName: String = PersonalizationDefaults.PREFERRED_NAME,
    val alwaysAddress: Boolean = true
)

object PersonalizationDefaults {
    const val PREFERRED_NAME = "Dipongkor"
}

/**
 * Builds the instruction added to the system prompt for every AI provider. The reply text is
 * what the device TTS engine speaks, so asking for the name inside the reply also covers voice.
 */
object PersonalizationPrompt {
    fun systemInstruction(settings: PersonalizationSettings, languageCode: String): String? {
        if (!settings.alwaysAddress) return null
        val name = settings.preferredName.trim()
        if (name.isEmpty()) return null

        val localized = localizedForm(name, languageCode)
        val scriptHint = if (localized != name) {
            " In ${languageCode} replies, write or pronounce it as “$localized” when natural; otherwise keep the exact spelling “$name”."
        } else {
            ""
        }

        return buildString {
            append("Personalization: the user's preferred name is “$name”.$scriptHint ")
            append("Address the user by this name naturally and respectfully in English, Bengali, and Hindi replies when it fits. ")
            append("Use it at most once per reply; never repeat it in every sentence. ")
            append("Keep the name in the response text so the spoken voice can pronounce it. ")
            append("If the user asks not to use the name, stop using it.")
        }.trim()
    }
}

/** Adds the preferred name once when a deterministic/local reply does not already use it. */
object PersonalizationReply {
    fun decorate(reply: String, settings: PersonalizationSettings, languageCode: String): String {
        if (!settings.alwaysAddress) return reply
        val name = settings.preferredName.trim()
        if (name.isEmpty() || reply.isBlank()) return reply

        if (nameForms(name, languageCode).any { reply.contains(it, ignoreCase = true) }) {
            return reply
        }
        return "${localizedForm(name, languageCode)}, $reply"
    }
}

private fun localizedForm(name: String, languageCode: String): String {
    if (!name.equals(PersonalizationDefaults.PREFERRED_NAME, ignoreCase = true)) return name
    return when {
        languageCode.startsWith("bn", ignoreCase = true) -> "দিপঙ্কর"
        languageCode.startsWith("hi", ignoreCase = true) -> "दिपोंकोर"
        else -> PersonalizationDefaults.PREFERRED_NAME
    }
}

private fun nameForms(name: String, languageCode: String): Set<String> =
    setOf(name, localizedForm(name, languageCode))
