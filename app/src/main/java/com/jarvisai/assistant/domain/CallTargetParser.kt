package com.jarvisai.assistant.domain

/**
 * Pure extraction of a WhatsApp call target from a multilingual voice transcript.
 * Phone numbers win over contact names; Bangla/Devanagari digits are normalized first.
 */
object CallTargetParser {

    private val fillers = setOf(
        "whatsapp", "hvvdh", "ওয়াটসঅ্যাপ", "ওয়াটসাপ", " হোয়াটসঅ্যাপ",
        "video", "call", "ভিডিও", "ভিডিওটা", "কল", "করো", "করুক", "করুন",
        "ভাই", "এই", "ইহ", "নাম্বার", "নাম্বারে", "নম্বর", "নম্বরে",
        "চালু", "কর", "প্লিজ", "please", "eda", "करो", "kar do", " चल दो"
    )

    fun extract(raw: String): String {
        val normalized = AlarmTimeParser.normalizeDigits(raw)
        val phone = phoneFrom(normalized)
        if (phone.replace("+", "").length >= 7) return phone

        var rest = normalized
        fillers.forEach { token ->
            rest = rest.replace(token.trim(), " ", ignoreCase = true)
        }
        return rest
            .split(Regex("\\s+"))
            .map { it.trim(' ', ',', '.', '-', '।') }
            .filter { it.isNotBlank() && it !in fillers }
            .joinToString(" ")
            .trim()
    }

    private fun phoneFrom(text: String): String {
        val hasPlus = text.trimStart().startsWith("+")
        val digits = text.filter { it.isDigit() }
        return if (hasPlus && digits.isNotEmpty()) "+$digits" else digits
    }
}
