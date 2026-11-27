package com.jarvisai.assistant.domain

import java.util.Calendar

/**
 * Result of understanding a spoken alarm request. [hasExplicitDate] is true for "today",
 * "tomorrow" or a numbered date; those need the in-app exact alarm because Android's system
 * Clock intent does not carry a calendar date.
 */
data class ParsedAlarm(
    val triggerAtMillis: Long,
    val label: String,
    val hasExplicitDate: Boolean
)

/**
 * Pure Bengali/English date-time parser. Kept free of Android classes so it can be unit-tested
 * on the JVM. [nowMillis] is injected to make every decision deterministic in tests.
 */
object AlarmTimeParser {

    private enum class DateMode { NONE, TODAY, TOMORROW, EXPLICIT }

    private enum class Period { NONE, MORNING, NOON, PM, NIGHT }

    private data class TimeOfDay(val hour: Int, val minute: Int)

    private val wordNumbers = linkedMapOf(
        "এক" to 1, "দুই" to 2, "তিন" to 3, "চার" to 4, "পাঁচ" to 5,
        "ছয়" to 6, "সাত" to 7, "আট" to 8, "নয়" to 9, "দশ" to 10,
        "এগারো" to 11, "বারো" to 12,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "eleven" to 11, "twelve" to 12
    )

    /** Converts Bengali and Devanagari digits into ASCII digits. */
    fun normalizeDigits(input: String): String = input.map { ch ->
        when (ch) {
            in '০'..'৯' -> ('0'.code + (ch.code - '০'.code)).toChar()
            in '०'..'९' -> ('0'.code + (ch.code - '०'.code)).toChar()
            else -> ch
        }
    }.joinToString("")

    fun parse(text: String, nowMillis: Long): ParsedAlarm? {
        val normalized = normalizeDigits(text)
        val lower = normalized.lowercase()
        if (!containsAny(lower, "এলার্ম", "alarm", "एलार्म", "রিমাইন্ডার", "reminder")) return null

        var working = normalized
        var dateMode = DateMode.NONE
        var explicitDay = -1

        when {
            containsAny(lower, "আগামীকাল", "tomorrow", "कल") -> dateMode = DateMode.TOMORROW
            containsAny(lower, "আজ", "today", "आज") -> dateMode = DateMode.TODAY
            else -> {
                val postfix = Regex("""(\d{1,2})\s*(?:তারিখ|তাৰিখ|তারিখে|th|st|nd|rd)""").find(lower)
                val prefix = Regex("""(?:তারিখ|date)\s*(\d{1,2})""").find(lower)
                val match = postfix ?: prefix
                if (match != null) {
                    explicitDay = match.groupValues[1].toIntOrNull() ?: -1
                    if (explicitDay in 1..31) {
                        dateMode = DateMode.EXPLICIT
                        working = working.replace(match.value, " ", ignoreCase = true)
                    }
                }
            }
        }

        val time = extractTime(working) ?: return null
        val adjustedHour = applyPeriod(time.hour, periodOf(lower))

        val calendar = Calendar.getInstance().apply { timeInMillis = nowMillis }
        when (dateMode) {
            DateMode.TOMORROW -> calendar.add(Calendar.DAY_OF_MONTH, 1)
            DateMode.EXPLICIT -> calendar.set(Calendar.DAY_OF_MONTH, explicitDay)
            DateMode.TODAY, DateMode.NONE -> Unit
        }
        calendar.set(Calendar.HOUR_OF_DAY, adjustedHour)
        calendar.set(Calendar.MINUTE, time.minute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)

        if (calendar.timeInMillis <= nowMillis) {
            if (dateMode == DateMode.EXPLICIT) calendar.add(Calendar.MONTH, 1)
            else calendar.add(Calendar.DAY_OF_MONTH, 1)
        }

        return ParsedAlarm(
            triggerAtMillis = calendar.timeInMillis,
            label = text.trim(),
            hasExplicitDate = dateMode != DateMode.NONE
        )
    }

    private fun extractTime(working: String): TimeOfDay? {
        Regex("""(\d{1,2})(?::(\d{2}))?""").find(working)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            if (hour in 0..23 && minute in 0..59) return TimeOfDay(hour, minute)
        }

        val lower = working.lowercase()
        val word = wordNumbers.keys.firstOrNull { lower.contains(it) } ?: return null
        val hour = wordNumbers[word] ?: return null
        val halfPast = containsAny(lower, "সাড়ে", "সাড়ে", "half past")
        return TimeOfDay(hour, if (halfPast) 30 else 0)
    }

    private fun periodOf(lower: String): Period = when {
        containsAny(lower, "রাত", "night", "रात") -> Period.NIGHT
        containsAny(lower, "সন্ধ্যা", "evening", "शाम") -> Period.PM
        containsAny(lower, "দুপুর", "noon", "বিকাল", "afternoon") -> Period.NOON
        containsAny(lower, "সকাল", "morning", "सुबह") -> Period.MORNING
        hasWord(lower, "pm") -> Period.PM
        hasWord(lower, "am") -> Period.MORNING
        else -> Period.NONE
    }

    private fun applyPeriod(hour: Int, period: Period): Int = when (period) {
        Period.NIGHT -> if (hour == 12) 0 else if (hour < 12) hour + 12 else hour
        Period.PM -> if (hour < 12) hour + 12 else hour
        Period.NOON -> if (hour < 12) 12 else hour
        Period.MORNING -> if (hour == 12) 0 else hour
        Period.NONE -> hour
    }

    private fun hasWord(text: String, word: String): Boolean =
        Regex("""\b$word\b""").containsMatchIn(text)

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any { it in text }
}
