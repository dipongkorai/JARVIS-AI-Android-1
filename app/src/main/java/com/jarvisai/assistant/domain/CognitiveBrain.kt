package com.jarvisai.assistant.domain

/** Pure routing plan. Android effects and all execution remain in their existing modules. */
sealed interface CognitivePlan {
    data class LocalActions(val actions: List<AssistantIntent>) : CognitivePlan
    data class Research(val query: String) : CognitivePlan
    data class ProviderRequest(val agent: AssistantAgent) : CognitivePlan
    data class OfflineReply(val message: String) : CognitivePlan
}

class CognitiveBrain {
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
