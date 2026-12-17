package com.jarvisai.assistant.domain.cognitive

/**
 * Probable conversational emotion derived from text cues.
 *
 * Text alone can never prove how a person feels, so every assessment is a
 * *signal with a confidence*, never a claim of certainty. The engine only
 * feeds tone choices; it never states an emotion as fact to the user.
 */
enum class EmotionSignal {
    HAPPY,
    SAD,
    FRUSTRATED,
    ANGRY,
    CONFUSED,
    EXCITED,
    CONCERNED,
    URGENT,
    JOKING,
    NEUTRAL
}

/** One probable emotion with its supporting evidence. */
data class EmotionAssessment(
    val signal: EmotionSignal,
    val confidence: Float,
    val matchedCues: List<String> = emptyList()
) {
    val isNeutral: Boolean get() = signal == EmotionSignal.NEUTRAL
    val isStrong: Boolean get() = confidence >= 0.5f
}

/** Real TTS parameters the emotion layer may adjust (only where the engine supports them). */
data class VoiceTone(
    val rateFactor: Float = 1f,
    val pitchFactor: Float = 1f
)

/**
 * Deterministic, provider-independent emotion cues for English, Bengali and
 * Hindi. Multilingual lexicons are matched on lowercase text; punctuation
 * (question marks, exclamation marks, ellipses) contributes weaker cues.
 */
object EmotionEngine {

    private data class Cue(val token: String, val weight: Float = 1f)

    private val lexicons: Map<EmotionSignal, List<Cue>> = mapOf(
        EmotionSignal.HAPPY to listOf(
            Cue("happy"), Cue("great news"), Cue("good news"), Cue("awesome"),
            Cue("wonderful"), Cue("thank you"), Cue("thanks a lot"),
            Cue("খুশি"), Cue("দারুণ"), Cue("ধন্যবাদ"), Cue("চমৎকার"),
            Cue("खुश"), Cue("धन्यवाद"), Cue("शानदार")
        ),
        EmotionSignal.SAD to listOf(
            Cue("sad"), Cue("unhappy"), Cue("lonely"), Cue("miss "), Cue("lost my"),
            Cue("depressed"), Cue("crying"), Cue("heartbroken"),
            Cue("দুঃখ"), Cue("কষ্ট"), Cue("একা"), Cue("কাঁদ"),
            Cue("दुख"), Cue("उदास"), Cue("अकेला")
        ),
        EmotionSignal.FRUSTRATED to listOf(
            Cue("stuck"), Cue("not working"), Cue("doesn't work"), Cue("still broken"),
            Cue("again and again"), Cue("annoying"), Cue("frustrat"),
            Cue("কাজ করছে না"), Cue("বারবার"), Cue("বিরক্ত"),
            Cue("काम नहीं कर रहा"), Cue("परेशान")
        ),
        EmotionSignal.ANGRY to listOf(
            Cue("angry"), Cue("furious"), Cue("hate"), Cue("ridiculous"), Cue("useless"),
            Cue("রাগ"), Cue("বিরক্ত"), Cue("গজব"),
            Cue("गुस्सा"), Cue("बकवास")
        ),
        EmotionSignal.CONFUSED to listOf(
            Cue("confused"), Cue("don't understand"), Cue("not sure"), Cue("what does"),
            Cue("how do i"), Cue("explain"),
            Cue("বুঝতে পারছি না"), Cue("কীভাবে"), Cue("কি মানে"),
            Cue("समझ नहीं"), Cue("कैसे")
        ),
        EmotionSignal.EXCITED to listOf(
            Cue("can't wait"), Cue("exciting"), Cue("amazing"), Cue("finally"),
            Cue("let's go"), Cue("yay"),
            Cue("দারুণ খবর"), Cue("অবশেষে"), Cue("চলো"),
            Cue("शानदार"), Cue("आखिरकार")
        ),
        EmotionSignal.CONCERNED to listOf(
            Cue("worried"), Cue("afraid"), Cue("scared"), Cue("anxious"), Cue("unsafe"),
            Cue("emergency"),
            Cue("ভয়"), Cue("চিন্তা"), Cue("আশঙ্কা"),
            Cue("डर"), Cue("चिंता")
        ),
        EmotionSignal.URGENT to listOf(
            Cue("urgent"), Cue("asap"), Cue("right now"), Cue("immediately"), Cue("quickly"),
            Cue("এখনই"), Cue("দ্রুত"), Cue("জরুরি"),
            Cue("तुरंत"), Cue("जल्दी"), Cue("ज़रूरी")
        ),
        EmotionSignal.JOKING to listOf(
            Cue("haha"), Cue("lol"), Cue("joking"), Cue("funny"), Cue("😂"),
            Cue("হাহা"), Cue("মজা"),
            Cue("हाहा"), Cue("मज़ाक")
        )
    )

    /** Priority when several signals tie: safety-relevant ones win over mood ones. */
    private val priority = listOf(
        EmotionSignal.URGENT,
        EmotionSignal.CONCERNED,
        EmotionSignal.ANGRY,
        EmotionSignal.FRUSTRATED,
        EmotionSignal.SAD,
        EmotionSignal.CONFUSED,
        EmotionSignal.EXCITED,
        EmotionSignal.HAPPY,
        EmotionSignal.JOKING
    )

    fun assess(text: String): EmotionAssessment {
        val normalized = text.lowercase().trim()
        if (normalized.isEmpty()) return EmotionAssessment(EmotionSignal.NEUTRAL, 0f)

        val scores = linkedMapOf<EmotionSignal, Float>()
        val cues = linkedMapOf<EmotionSignal, MutableList<String>>()

        lexicons.forEach { (signal, signalCues) ->
            signalCues.forEach { cue ->
                if (cue.token.isNotBlank() && normalized.contains(cue.token) && !isNegated(normalized, cue.token)) {
                    scores[signal] = (scores[signal] ?: 0f) + cue.weight
                    cues.getOrPut(signal) { mutableListOf() }.add(cue.token)
                }
            }
        }

        // Punctuation only nudges, it never decides alone.
        if (normalized.endsWith("!!") || normalized.count { it == '!' } >= 2) {
            scores[EmotionSignal.EXCITED] = (scores[EmotionSignal.EXCITED] ?: 0f) + 0.4f
        }
        if (normalized.count { it == '?' } >= 2) {
            scores[EmotionSignal.CONFUSED] = (scores[EmotionSignal.CONFUSED] ?: 0f) + 0.3f
        }

        val best = priority.firstOrNull { (scores[it] ?: 0f) > 0f }
            ?: return EmotionAssessment(EmotionSignal.NEUTRAL, 0f)
        val raw = scores.getValue(best)
        val confidence = (raw / 3f).coerceIn(0.2f, 0.95f)
        return EmotionAssessment(best, confidence, cues[best]?.distinct().orEmpty())
    }

    /** "not happy" must not read as HAPPY. Only a simple, local negation check. */
    private fun isNegated(text: String, token: String): Boolean {
        val index = text.indexOf(token)
        if (index <= 0) return false
        val window = text.substring((index - 5).coerceAtLeast(0), index)
        return window.contains("not ") || window.contains("no ") ||
            window.contains("নই") || window.contains("नहीं")
    }

    /**
     * Prompt guidance handed to AI providers. It asks for tone adaptation but
     * forbids claiming to know feelings.
     */
    fun toneInstruction(assessment: EmotionAssessment, languageCode: String): String? {
        if (assessment.isNeutral) return null
        val tone = when (assessment.signal) {
            EmotionSignal.SAD -> "The user may be feeling low. Respond with warmth and empathy, acknowledge briefly, and offer one concrete way to help. Never say you know exactly how they feel."
            EmotionSignal.FRUSTRATED -> "The user sounds frustrated. Stay calm, skip cheerfulness, and give a direct, practical answer first."
            EmotionSignal.ANGRY -> "The user may be upset. Stay respectful and calm, do not argue, and focus on resolving the actual problem."
            EmotionSignal.CONFUSED -> "The user seems confused. Explain simply, step by step, and ask one short clarifying question if needed."
            EmotionSignal.EXCITED -> "The user sounds excited. Match that energy lightly while staying useful."
            EmotionSignal.HAPPY -> "The user sounds positive. Keep a warm, friendly tone without overdoing it."
            EmotionSignal.CONCERNED -> "The user may be worried. Be reassuring, accurate and calm; do not minimize their concern."
            EmotionSignal.URGENT -> "The user indicates urgency. Be brief and act-oriented; put the most important step first."
            EmotionSignal.JOKING -> "The user is probably joking. Respond naturally with light humor, then stay helpful."
            EmotionSignal.NEUTRAL -> return null
        }
        val languageNote = if (languageCode.startsWith("bn", ignoreCase = true)) {
            " Reply in natural Bangladeshi Bengali."
        } else {
            ""
        }
        return "Emotional context (probable, confidence ${(assessment.confidence * 100).toInt()}%, not certain): $tone$languageNote"
    }

    /**
     * Real Android TTS rate/pitch nudges. Engines that ignore setSpeechRate or
     * setPitch simply keep their defaults; nothing is faked.
     */
    fun voiceTone(signal: EmotionSignal): VoiceTone = when (signal) {
        EmotionSignal.SAD -> VoiceTone(rateFactor = 0.92f, pitchFactor = 0.96f)
        EmotionSignal.FRUSTRATED -> VoiceTone(rateFactor = 0.97f, pitchFactor = 0.98f)
        EmotionSignal.ANGRY -> VoiceTone(rateFactor = 0.96f, pitchFactor = 0.97f)
        EmotionSignal.CONFUSED -> VoiceTone(rateFactor = 0.95f, pitchFactor = 1.0f)
        EmotionSignal.EXCITED -> VoiceTone(rateFactor = 1.06f, pitchFactor = 1.05f)
        EmotionSignal.HAPPY -> VoiceTone(rateFactor = 1.03f, pitchFactor = 1.03f)
        EmotionSignal.CONCERNED -> VoiceTone(rateFactor = 0.94f, pitchFactor = 0.97f)
        EmotionSignal.URGENT -> VoiceTone(rateFactor = 1.08f, pitchFactor = 1.02f)
        EmotionSignal.JOKING -> VoiceTone(rateFactor = 1.04f, pitchFactor = 1.06f)
        EmotionSignal.NEUTRAL -> VoiceTone()
    }
}
