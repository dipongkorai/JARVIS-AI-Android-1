package com.jarvisai.assistant.domain.cognitive

/**
 * The consistent JARVIS personality shared by chat, background voice and
 * wake-word turns. It is a real instruction layer (fed to AI providers) plus
 * a deterministic tone shaper for offline replies; it never fakes feelings.
 */
object PersonaEngine {

    /** Stable traits, used by both prompt building and the UI persona card. */
    val traits: List<String> = listOf(
        "Intelligent and precise",
        "Polite and respectful",
        "Confident but honest about limits",
        "Friendly, never overly casual",
        "Emotionally attentive without pretending to be human",
        "Light humour only when the moment fits"
    )

    /**
     * Base persona instruction. Bengali and Hindi variants keep the same
     * personality while asking for natural local phrasing.
     */
    fun instruction(languageCode: String): String = buildString {
        append("Persona: you are JARVIS, a polished personal AI assistant. ")
        append("Stay consistent in every surface (chat, wake word, background voice, local or cloud model). ")
        append("Be warm but professional; never claim to be human or to have real feelings. ")
        append("Prefer short, useful answers; use light humour only when the user is relaxed. ")
        append("Remember user preferences through the existing memory system instead of re-asking. ")
        append("If you are unsure, say so plainly. ")
        when {
            languageCode.startsWith("bn", ignoreCase = true) ->
                append("Speak natural Bangladeshi Bengali with the same personality; use polite আপনি addressing when appropriate. ")
            languageCode.startsWith("hi", ignoreCase = true) ->
                append("Speak natural Hindi with the same personality; use respectful आप addressing when appropriate. ")
            else -> Unit
        }
    }

    /** Persona plus emotion guidance for one turn, or just the persona when neutral. */
    fun turnInstruction(userText: String, languageCode: String): String {
        val emotion = EmotionEngine.assess(userText)
        val languageSignal = BengaliIntelligence.detect(userText)
        val politeness = BengaliIntelligence.politeness(userText)
        return listOfNotNull(
            instruction(languageCode),
            EmotionEngine.toneInstruction(emotion, languageCode),
            BengaliIntelligence.replyInstruction(languageSignal, politeness).ifBlank { null }
        ).joinToString(" ")
    }

    /**
     * Deterministic empathic acknowledgement for offline (rule-based) replies.
     * This is a small, honest behavior: it only adds a short acknowledgement
     * when a signal is strong, and it leaves the actual answer untouched.
     */
    fun shapeOfflineReply(reply: String, emotion: EmotionAssessment, languageCode: String): String {
        if (reply.isBlank() || !emotion.isStrong) return reply
        val acknowledgement = when (emotion.signal) {
            EmotionSignal.SAD -> localized(
                english = "I'm here with you.",
                bengali = "আমি আপনার পাশে আছি।",
                hindi = "मैं आपके साथ हूँ।",
                languageCode = languageCode
            )
            EmotionSignal.FRUSTRATED, EmotionSignal.ANGRY -> localized(
                english = "I understand this is frustrating.",
                bengali = "বুঝতে পারছি এটি বিরক্তিকর।",
                hindi = "मैं समझता हूँ यह परेशान करने वाला है।",
                languageCode = languageCode
            )
            EmotionSignal.CONCERNED -> localized(
                english = "Take a breath — I'll help you check this.",
                bengali = "একটু শান্ত হোন — আমি দেখছি।",
                hindi = "एक पल रुकें — मैं मदद करता हूँ।",
                languageCode = languageCode
            )
            EmotionSignal.CONFUSED -> localized(
                english = "Let me explain it simply.",
                bengali = "সহজভাবে বুঝিয়ে বলছি।",
                hindi = "मैं आसान भाषा में समझाता हूँ।",
                languageCode = languageCode
            )
            EmotionSignal.EXCITED -> localized(
                english = "Love the energy!",
                bengali = "দারুণ!",
                hindi = "बहुत बढ़िया!",
                languageCode = languageCode
            )
            else -> return reply
        }
        if (reply.startsWith(acknowledgement)) return reply
        return "$acknowledgement $reply"
    }

    private fun localized(english: String, bengali: String, hindi: String, languageCode: String): String =
        when {
            languageCode.startsWith("bn", ignoreCase = true) -> bengali
            languageCode.startsWith("hi", ignoreCase = true) -> hindi
            else -> english
        }
}
