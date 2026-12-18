package com.jarvisai.assistant.domain

/**
 * Strongly-typed, locally allowlisted device intents.
 * Security rule: Raw AI model completions are NEVER parsed or executed as arbitrary system commands.
 * High-risk actions (Phone Calls, SMS) always require explicit user confirmation in the UI.
 */
sealed interface AssistantIntent {
    data object IncreaseVolume : AssistantIntent
    data object DecreaseVolume : AssistantIntent
    data object MuteMedia : AssistantIntent
    data object IncreaseBrightness : AssistantIntent
    data object DecreaseBrightness : AssistantIntent
    data class Flashlight(val enabled: Boolean) : AssistantIntent
    data object BatteryStatus : AssistantIntent

    /** Reads the notifications already captured by the authorized listener. */
    data object ReadNotifications : AssistantIntent
    data object OpenWifiSettings : AssistantIntent
    data object OpenBluetoothSettings : AssistantIntent
    data object OpenYouTube : AssistantIntent
    data class SearchYouTube(val query: String) : AssistantIntent
    data object MediaPlayPause : AssistantIntent
    data object MediaNext : AssistantIntent
    data object OpenInstagram : AssistantIntent
    data object TakeScreenshot : AssistantIntent
    data object OpenPowerMenu : AssistantIntent
    data class CallContactConfirm(val target: String) : AssistantIntent
    data class SendSmsConfirm(val recipient: String, val body: String) : AssistantIntent
    data class LaunchAppByName(val appName: String) : AssistantIntent
    data class SaveNote(val content: String) : AssistantIntent
    data object OpenOcrScanner : AssistantIntent
    data object OpenQrScanner : AssistantIntent
    data object OpenInstagramReels : AssistantIntent
    data class WhatsAppVideoCallConfirm(val target: String) : AssistantIntent
    data class WhatsAppMessageConfirm(val target: String, val body: String) : AssistantIntent
    data class SetAlarm(
        val triggerAtMillis: Long,
        val label: String,
        val hasExplicitDate: Boolean
    ) : AssistantIntent
    data object EnableBackgroundMode : AssistantIntent
    data object DisableBackgroundMode : AssistantIntent
    data object None : AssistantIntent
}

object IntentParser {

    fun parse(
        input: String,
        nowMillis: Long = System.currentTimeMillis()
    ): AssistantIntent {
        val raw = input.trim()
        val lower = raw.lowercase()
        val parsedAlarm = AlarmTimeParser.parse(raw, nowMillis)
        val parsedWhatsAppMessage = parseWhatsAppMessage(raw)

        return when {
            // Volume (English / Bengali / Hindi phrases)
            containsAny(lower, "increase volume", "volume up", "louder", "ভলিউম বাড়াও", "आवाज़ बढ़ाओ") ->
                AssistantIntent.IncreaseVolume
            containsAny(lower, "decrease volume", "volume down", "quieter", "ভলিউম কমাও", "आवाज़ कम करो") ->
                AssistantIntent.DecreaseVolume
            containsAny(lower, "mute volume", "mute media", "silence media", "মিউট করো") ->
                AssistantIntent.MuteMedia

            // Brightness
            containsAny(lower, "increase brightness", "brightness up", "brighter", "ব্রাইটনেস বাড়াও") ->
                AssistantIntent.IncreaseBrightness
            containsAny(lower, "decrease brightness", "brightness down", "dim screen", "ব্রাইটনেস কমাও") ->
                AssistantIntent.DecreaseBrightness

            // Flashlight
            containsAny(lower, "turn on flashlight", "flashlight on", "torch on", "টর্চ অন", "ফ্ল্যাশলাইট অন", "फ्लैशलाइट चालू") ->
                AssistantIntent.Flashlight(true)
            containsAny(lower, "turn off flashlight", "flashlight off", "torch off", "টর্চ অফ", "ফ্ল্যাশলাইট অফ", "फ्लैशलाइट बंद") ->
                AssistantIntent.Flashlight(false)

            // Battery
            containsAny(lower, "battery status", "battery level", "check battery", "ব্যাটারি কত", "बैटरी कितनी") ->
                AssistantIntent.BatteryStatus

            // Notification reading (existing authorized listener only; never requests new access)
            containsAny(
                lower,
                "read my notifications", "read notifications", "check notifications",
                "any notifications", "what notifications",
                "নোটিফিকেশন পড়ো", "নোটিফিকেশন দেখাও",
                "नोटिफिकेशन पढ़ो", "नोटिफिकेशन दिखाओ"
            ) -> AssistantIntent.ReadNotifications

            // Settings Panels (Android 10+ compliant)
            containsAny(lower, "wifi settings", "open wifi", "wi-fi settings", "ওয়াইফাই সেটিংস") ->
                AssistantIntent.OpenWifiSettings
            containsAny(lower, "bluetooth settings", "open bluetooth", "ব্লুটুথ সেটিংস") ->
                AssistantIntent.OpenBluetoothSettings

            // Background command mode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অন", "ব্যাকগ্রাউন্ডে চলো", "পেছনে থেকে শুনো", "background mode on", "keep listening in background") ->
                AssistantIntent.EnableBackgroundMode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অফ", "ব্যাকগ্রাউন্ড বন্ধ", "background mode off") ->
                AssistantIntent.DisableBackgroundMode

            // YouTube Voice Search & App
            lower.startsWith("search youtube for ") ->
                AssistantIntent.SearchYouTube(raw.substringAfter("for ", "").trim())
            lower.startsWith("play ") && " on youtube" in lower ->
                AssistantIntent.SearchYouTube(raw.substringAfter(" ", "").substringBeforeLast(" on youtube", "").trim())
            containsAny(lower, "open youtube", "ইউটিউব খোলো", "यूट्यूब खोलो") ->
                AssistantIntent.OpenYouTube

            // Media controls
            containsAny(lower, "pause video", "pause music", "play music", "resume playback") ->
                AssistantIntent.MediaPlayPause
            containsAny(lower, "next video", "next track", "skip track") ->
                AssistantIntent.MediaNext

            // Instagram
            containsAny(lower, "open reels", "instagram reels", "রেলসে যাও", "রেলস খোলো", "রিলস খোলো", "ইনস্টাগ্রাম রেলস", "रील्स") ->
                AssistantIntent.OpenInstagramReels
            containsAny(lower, "open instagram", "ইনস্টাগ্রাম খোলো", "इंस्टाग्राम खोलो") ->
                AssistantIntent.OpenInstagram

            // Accessibility actions (only active when user explicitly enables Accessibility Service)
            containsAny(lower, "take screenshot", "capture screen", "স্ক্রিনশট নাও") ->
                AssistantIntent.TakeScreenshot
            containsAny(lower, "power menu", "open power dialog") ->
                AssistantIntent.OpenPowerMenu

            // Scanners & Notes
            containsAny(lower, "scan text", "open ocr", "read text from camera") ->
                AssistantIntent.OpenOcrScanner
            containsAny(lower, "scan qr", "qr scanner", "qr code") ->
                AssistantIntent.OpenQrScanner
            lower.startsWith("take a note:") || lower.startsWith("save note:") ->
                AssistantIntent.SaveNote(raw.substringAfter(":").trim())

            parsedWhatsAppMessage != null -> parsedWhatsAppMessage

            // Date/time alarm or reminder — parsed locally before any AI request.
            parsedAlarm != null -> AssistantIntent.SetAlarm(
                triggerAtMillis = parsedAlarm.triggerAtMillis,
                label = parsedAlarm.label,
                hasExplicitDate = parsedAlarm.hasExplicitDate
            )

            // WhatsApp video call always needs explicit confirmation.
            containsAny(
                lower,
                "whatsapp video call", "whatsapp call", "hvvdh",
                "ভিডিও কল", "ওয়াটসঅ্যাপে কল", "ওয়াটসঅ্যাপ ভিডিও কল",
                "वीडियो कॉल"
            ) -> AssistantIntent.WhatsAppVideoCallConfirm(CallTargetParser.extract(raw))

            // Confirmed Calls & SMS
            lower.startsWith("call ") && raw.length > 5 ->
                AssistantIntent.CallContactConfirm(raw.substringAfter("call ").trim())
            lower.startsWith("send sms to ") && ":" in raw -> {
                val target = raw.substringAfter("to ").substringBefore(":").trim()
                val body = raw.substringAfter(":").trim()
                AssistantIntent.SendSmsConfirm(target, body)
            }

            // Generic app launching
            lower.startsWith("open app ") && raw.length > 9 ->
                AssistantIntent.LaunchAppByName(raw.substringAfter("open app ").trim())

            else -> AssistantIntent.None
        }
    }

    /** Parses short, explicit command chains while keeping message bodies intact. */
    fun parseSequence(input: String, nowMillis: Long = System.currentTimeMillis()): List<AssistantIntent> {
        val raw = input.trim()
        if (raw.isEmpty()) return emptyList()
        val single = parse(raw, nowMillis)
        if (single is AssistantIntent.WhatsAppMessageConfirm ||
            single is AssistantIntent.SendSmsConfirm ||
            single is AssistantIntent.WhatsAppVideoCallConfirm ||
            single is AssistantIntent.SaveNote ||
            single is AssistantIntent.SearchYouTube ||
            single is AssistantIntent.SetAlarm
        ) return listOf(single)

        val parts = raw.split(
            Regex("(?i)\\s*(?:,?\\s+and then\\s+|,?\\s+then\\s+|,?\\s+and\\s+|[,;]\\s*|\\s+তারপর\\s+|\\s+এরপর\\s+|\\s+এবং\\s+)\\s*"),
            limit = MAX_SEQUENCE_STEPS + 1
        ).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size <= 1) return listOf(single)
        if (parts.size > MAX_SEQUENCE_STEPS) return listOf(AssistantIntent.None)
        val intents = parts.map { parse(it, nowMillis) }
        return if (intents.any { it == AssistantIntent.None }) listOf(AssistantIntent.None) else intents
    }

    private fun parseWhatsAppMessage(raw: String): AssistantIntent.WhatsAppMessageConfirm? {
        val patterns = listOf(
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s*:\\s*(.+)$"),
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s+(?:saying|with text|message is)\\s+(.+)$"),
            Regex("^(?:হোয়াটসঅ্যাপে|হোয়াটসাপে)\\s*(.+?)\\s*(?:কে|র কাছে)\\s*(?:মেসেজ|বার্তা)\\s*পাঠাও\\s*[:：]\\s*(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(raw) ?: continue
            return AssistantIntent.WhatsAppMessageConfirm(
                target = match.groupValues[1].trim(),
                body = match.groupValues[2].trim()
            )
        }
        return null
    }

    /** Removes the wake phrase from a recognized utterance so the rest can be executed directly. */
    fun stripWakePhrase(transcript: String, wakePhrase: String): String {
        val phrase = wakePhrase.trim()
        if (phrase.isEmpty()) return transcript.trim()
        val cleaned = transcript.trim()
        if (cleaned.startsWith(phrase, ignoreCase = true)) {
            return cleaned.substring(phrase.length).trimStart(' ', ',', '.', '।', '-')
        }
        val index = cleaned.lowercase().indexOf(phrase.lowercase())
        return if (index >= 0) {
            (cleaned.substring(0, index) + " " + cleaned.substring(index + phrase.length)).trim()
        } else {
            cleaned
        }
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any { it in text }

    private const val MAX_SEQUENCE_STEPS = 5
}
