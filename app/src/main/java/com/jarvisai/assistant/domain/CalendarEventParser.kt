package com.jarvisai.assistant.domain

import java.util.Calendar

data class ParsedCalendarEvent(
    val title: String,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val location: String = ""
)

/**
 * Pure EN / BN / HI parser for calendar event creation commands (S15.6).
 * Extracts title, optional start/end timestamps (1h default duration), and optional location.
 * Never invents missing dates/times: when no time/date is supplied, startMillis stays null so
 * the system Calendar app lets the user pick it directly.
 */
object CalendarEventParser {

    private val PREFIXES = listOf(
        "create calendar event ",
        "add calendar event ",
        "schedule calendar event ",
        "create event ",
        "add event ",
        "schedule event ",
        "schedule meeting ",
        "ক্যালেন্ডার ইভেন্ট তৈরি করো ",
        "ক্যালেন্ডার ইভেন্ট যোগ করো ",
        "ইভেন্ট তৈরি করো ",
        "ইভেন্ট যোগ করো ",
        "कैलेंडर इवेंट बनाओ ",
        "कैलेंडर इवेंट जोड़ो ",
        "इवेंट बनाओ "
    )

    fun parse(raw: String, nowMillis: Long = System.currentTimeMillis()): ParsedCalendarEvent? {
        val trimmed = raw.trim()
        val lower = trimmed.lowercase()
        val matchedPrefix = PREFIXES.firstOrNull { lower.startsWith(it) } ?: return null
        val rest = trimmed.substring(matchedPrefix.length).trim()
        if (rest.isBlank()) return null

        val normalized = AlarmTimeParser.normalizeDigits(rest)
        var working = normalized

        // Extract optional location: " location <loc>" or " in <loc>" at the tail
        var location = ""
        val locMatch = Regex("""(?i)\s+(?:location|venue)\s+(.+)$""").find(working)
        if (locMatch != null) {
            location = locMatch.groupValues[1].trim().take(120)
            working = working.substring(0, locMatch.range.first).trim()
        }

        // Parse optional date & time via AlarmTimeParser by feeding a synthetic alarm prefix
        val parsedTiming = extractTiming(working, nowMillis)
        val cleanTitle = cleanTitle(working, parsedTiming?.matchedTokens.orEmpty())
            .ifBlank { working.trim() }
            .take(120)
        if (cleanTitle.isBlank()) return null

        val start = parsedTiming?.startMillis
        val end = start?.plus(DEFAULT_DURATION_MS)
        return ParsedCalendarEvent(
            title = cleanTitle,
            startMillis = start,
            endMillis = end,
            location = location
        )
    }

    private data class TimingResult(val startMillis: Long, val matchedTokens: List<String>)

    private fun extractTiming(text: String, nowMillis: Long): TimingResult? {
        val lower = text.lowercase()
        val hasTime = Regex("""\b\d{1,2}(?::\d{2})?\s*(?:am|pm)?\b""").containsMatchIn(lower) ||
            listOf("সকাল", "দুপুর", "বিকাল", "সন্ধ্যা", "রাত", "सुबह", "शाम", "रात").any { it in lower }
        val hasDate = listOf("today", "tomorrow", "আজ", "আগামীকাল", "आज", "कल").any { it in lower } ||
            Regex("""\b\d{1,2}\s*(?:th|st|nd|rd|তারিখ|তাৰিখ|তারিখে)\b""").containsMatchIn(lower)

        if (!hasTime && !hasDate) return null

        // If user gave a date ("tomorrow") without a time, default to 09:00 AM on that date.
        val probeText = if (hasTime) "alarm $text" else "alarm $text 9:00 am"
        val parsed = AlarmTimeParser.parse(probeText, nowMillis) ?: return null

        val matched = mutableListOf<String>()
        listOf(
            Regex("""(?i)\b(?:on\s+)?(?:today|tomorrow)\b"""),
            Regex("""(?:আজ|আগামীকাল|आज|कल)"""),
            Regex("""(?i)\b(?:at\s+)?\d{1,2}(?::\d{2})?\s*(?:am|pm)\b"""),
            Regex("""(?i)\bat\s+\d{1,2}(?::\d{2})?\b"""),
            Regex("""\b\d{1,2}\s*(?:th|st|nd|rd|তারিখ|তাৰিখ|তারিখে)\b"""),
            Regex("""(?:সকাল|দুপুর|বিকাল|সন্ধ্যা|রাত|सुबह|शाम|रात)\s*\d{1,2}(?::\d{2})?\s*(?:টা|টায়|बजे)?""")
        ).forEach { regex ->
            regex.findAll(text).forEach { matched += it.value }
        }
        return TimingResult(parsed.triggerAtMillis, matched)
    }

    private fun cleanTitle(original: String, matchedTokens: List<String>): String {
        var result = original
        matchedTokens.sortedByDescending { it.length }.forEach { token ->
            result = result.replace(token, " ", ignoreCase = true)
        }
        return result.replace(Regex("""\s+"""), " ")
            .trim(' ', '-', ':', ',', '.')
    }

    private const val DEFAULT_DURATION_MS = 60 * 60 * 1000L
}
