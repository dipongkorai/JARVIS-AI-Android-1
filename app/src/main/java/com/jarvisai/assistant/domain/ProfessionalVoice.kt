package com.jarvisai.assistant.domain

/**
 * Pure model for the optional professional Bengali speaking style.
 * No Android classes here so the tone rules can be JVM-tested.
 */
data class VoiceCadence(
    val rate: Float,
    val pitch: Float
)

object ProfessionalVoice {

    /**
     * Instruction added to the system prompt. It only applies when the user explicitly enables
     * the option and the requested locale is Bengali; other languages keep their normal style.
     */
    fun systemInstruction(enabled: Boolean, languageCode: String): String? {
        if (!enabled || !languageCode.startsWith("bn", ignoreCase = true)) return null
        return buildString {
            append("Style: respond in polished, professional Bengali (শুদ্ধ ও প্রচলিত বাংলা). ")
            append("Sound calm, confident, respectful and concise, like a capable personal assistant. ")
            append("Use 'আপনি' style address where natural. ")
            append("Avoid slang, filler words and unnecessary English mixing. ")
            append("Keep English only for proper nouns, app names or technical terms the user uses. ")
            append("Do not repeat the user's name in every sentence.")
        }.trim()
    }

    /**
     * A subtle cadence shift for Android TTS. Base slider values are preserved so a user's own
     * speed/pitch choice is still respected; this only nudges it toward a steadier delivery.
     */
    fun cadence(
        enabled: Boolean,
        languageCode: String,
        baseRate: Float,
        basePitch: Float
    ): VoiceCadence {
        if (!enabled || !languageCode.startsWith("bn", ignoreCase = true)) {
            return VoiceCadence(baseRate, basePitch)
        }
        return VoiceCadence(
            rate = (baseRate * 0.94f).coerceIn(0.6f, 1.5f),
            pitch = (basePitch * 0.94f).coerceIn(0.5f, 2.0f)
        )
    }
}
