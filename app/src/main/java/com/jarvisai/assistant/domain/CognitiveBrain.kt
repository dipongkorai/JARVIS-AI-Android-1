package com.jarvisai.assistant.domain

import com.jarvisai.assistant.domain.brain.*

/** Pure routing plan. Android effects and all execution remain in their existing modules. */
sealed interface CognitivePlan {
    data class LocalActions(val actions: List<AssistantIntent>) : CognitivePlan
    data class Research(val query: String) : CognitivePlan
    data class ProviderRequest(val agent: AssistantAgent) : CognitivePlan
    data class OfflineReply(val message: String) : CognitivePlan
}

data class VisionObservation(val faceCount: Int, val smilingCue: Boolean, val eyesClosedCue: Boolean)

class CognitiveBrain {
    // Self-owned cognitive brain engines (Phase 2 integration).
    val reasoningEngine: ReasoningEngine = ReasoningEngine
    val decisionEngine: DecisionEngine = DecisionEngine
    val contextEngine: ContextAwarenessEngine = ContextAwarenessEngine
    val workingMemory: WorkingMemory = WorkingMemory()
    val longTermMemory: LongTermMemory = InMemoryLongTermMemory()
    val memoryRetrieval: MemoryRetrieval = MemoryRetrieval
    val memoryRetention: MemoryRetention = MemoryRetention
    val memoryExport: MemoryExport = MemoryExport
    val memoryInferenceEngine: MemoryInferenceEngine = MemoryInferenceEngine
    val episodicMemory: EpisodicMemory = InMemoryEpisodicMemory()
    val knowledgeGraph: KnowledgeGraph = KnowledgeGraph()
    val planningEngine: PlanningEngine = PlanningEngine()
    val personalityEngine: PersonalityEngine = PersonalityEngine
    val emotionalContextEngine: EmotionalContextEngine = EmotionalContextEngine
    val selfReflectionEngine: SelfReflectionEngine = SelfReflectionEngine
    val controlledSelfCorrection: ControlledSelfCorrection = ControlledSelfCorrection
    val toolExecutionEngine: ToolExecutionEngine = ToolExecutionEngine()
    val actionVerificationEngine: ActionVerificationEngine = ActionVerificationEngine()

    fun respondToVision(observation: VisionObservation, languageCode: String, variation: Int = 0): String? =
        VisionContextEngine.faceSummary(
            faceCount = observation.faceCount,
            smiling = observation.smilingCue,
            eyesClosed = observation.eyesClosedCue,
            bengali = languageCode.startsWith("bn", ignoreCase = true),
            variation = variation
        )

    fun answerVisionQuestion(
        question: String,
        observation: VisionObservation,
        visibleText: String,
        languageCode: String
    ): String {
        val wantsText = question.contains("text", ignoreCase = true) || question.contains("লেখা") || question.contains("পড়")
        if (wantsText && visibleText.isNotBlank()) {
            return if (languageCode.startsWith("bn", ignoreCase = true)) "ক্যামেরায় দেখা লেখা: $visibleText" else "Text visible in the camera: $visibleText"
        }
        val asksObjects = listOf("what is", "what do you see", "describe", "object", "see", "দেখ", "বস্তু", "জিনিস").any { question.contains(it, ignoreCase = true) }
        if (asksObjects) {
            return if (languageCode.startsWith("bn", ignoreCase = true)) {
                "এই সংস্করণে আমি মুখের অবস্থান ও দৃশ্যমান লেখা বিশ্লেষণ করতে পারি। সাধারণ বস্তু শনাক্ত করার মডেল এখনো যুক্ত হয়নি।"
            } else {
                "This version can track faces and read visible text. A general object recognition model is not integrated yet."
            }
        }
        val greeting = respondToVision(observation, languageCode)
        return greeting ?: if (languageCode.startsWith("bn", ignoreCase = true)) "ক্যামেরায় এখনো কোনো মুখ দেখা যাচ্ছে না।" else "I do not see a face in the current camera frame."
    }

    fun plan(
        input: String,
        agent: AssistantAgent,
        internetAvailable: Boolean,
        languageCode: String
    ): CognitivePlan {
        val text = input.trim()
        val actions = IntentParser.parseSequence(text)
        if (actions.any { it != AssistantIntent.None }) {
            return CognitivePlan.LocalActions(actions)
        }

        val lower = text.lowercase()
        val explicitResearch = lower.startsWith("research ") || lower.startsWith("search web ")
        if (agent == AssistantAgent.RESEARCH || explicitResearch) {
            if (!internetAvailable) return CognitivePlan.OfflineReply(offlineMessage(languageCode))
            val query = when {
                lower.startsWith("research ") -> text.substringAfter(" ").trim()
                lower.startsWith("search web ") -> text.substringAfter(" ").substringAfter(" ").trim()
                else -> text
            }
            return CognitivePlan.Research(query)
        }

        return if (internetAvailable) {
            CognitivePlan.ProviderRequest(agent)
        } else {
            CognitivePlan.OfflineReply(offlineMessage(languageCode))
        }
    }

    private fun offlineMessage(languageCode: String): String = when {
        languageCode.startsWith("bn", ignoreCase = true) -> "ইন্টারনেট সংযোগ নেই। ফোনের সমর্থিত লোকাল কমান্ড ও সংরক্ষিত নোট ব্যবহার করতে পারি; AI উত্তর বা ওয়েব গবেষণার জন্য সংযোগ ফিরলে আবার চেষ্টা করুন।"
        languageCode.startsWith("hi", ignoreCase = true) -> "इंटरनेट उपलब्ध नहीं है। मैं समर्थित स्थानीय फ़ोन कमांड और सहेजे गए नोट इस्तेमाल कर सकता हूँ; AI उत्तर या वेब शोध के लिए कनेक्शन लौटने पर फिर कोशिश करें।"
        else -> "You're offline. I can still handle supported local phone commands and saved notes; reconnect to use AI responses or web research."
    }
}
