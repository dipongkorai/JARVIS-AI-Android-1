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
    data object None : AssistantIntent
}

object IntentParser {

    fun parse(input: String): AssistantIntent {
        val raw = input.trim()
        val lower = raw.lowercase()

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

            // Settings Panels (Android 10+ compliant)
            containsAny(lower, "wifi settings", "open wifi", "wi-fi settings", "ওয়াইফাই সেটিংস") ->
                AssistantIntent.OpenWifiSettings
            containsAny(lower, "bluetooth settings", "open bluetooth", "ব্লুটুথ সেটিংস") ->
                AssistantIntent.OpenBluetoothSettings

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
            containsAny(lower, "open instagram", "open reels", "ইনস্টাগ্রাম খোলো", "इंस्टाग्राम खोलो") ->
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

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any { it in text }
}
