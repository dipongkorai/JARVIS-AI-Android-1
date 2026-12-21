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
    data class SetVolumePercent(val percent: Int, val stream: String = "media") : AssistantIntent
    data object IncreaseBrightness : AssistantIntent
    data object DecreaseBrightness : AssistantIntent
    data class SetBrightnessPercent(val percent: Int) : AssistantIntent
    data class Flashlight(val enabled: Boolean) : AssistantIntent
    data object BatteryStatus : AssistantIntent
    data object ConnectivityStatus : AssistantIntent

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
    data object AccessibilityScrollDown : AssistantIntent
    data object AccessibilityScrollUp : AssistantIntent
    data object AccessibilityBack : AssistantIntent
    data object AccessibilityHome : AssistantIntent
    data object AccessibilityReadScreen : AssistantIntent
    data class AccessibilityTypeText(val text: String) : AssistantIntent
    data class AccessibilityTapText(val target: String) : AssistantIntent
    data class AccessibilityFindText(val query: String) : AssistantIntent
    data class AccessibilityLongPressText(val target: String) : AssistantIntent
    data class AccessibilitySwipe(val direction: String) : AssistantIntent
    data class CallContactConfirm(val target: String) : AssistantIntent
    data class SendSmsConfirm(val recipient: String, val body: String) : AssistantIntent
    data class LaunchAppByName(val appName: String) : AssistantIntent
    data class SaveNote(val content: String) : AssistantIntent
    data object OpenOcrScanner : AssistantIntent
    data object OpenQrScanner : AssistantIntent
    data class NavigateTo(val destination: String, val startNavigation: Boolean = false) : AssistantIntent
    data class OpenCalendarCreate(
        val title: String,
        val startMillis: Long? = null,
        val endMillis: Long? = null,
        val location: String = ""
    ) : AssistantIntent
    data class WeatherQuery(val location: String = "") : AssistantIntent
    data object OpenInstagramReels : AssistantIntent
    data class WhatsAppVideoCallConfirm(val target: String) : AssistantIntent
    data class WhatsAppMessageConfirm(val target: String, val body: String) : AssistantIntent
    data class EmailConfirm(val to: String, val subject: String, val body: String) : AssistantIntent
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
        // Politeness and address prefixes ("please", "দয়া করে", "कृपया", "Hey Jarvis")
        // are stripped before matching so polite requests behave like imperatives.
        // Only the leading tokens are removed; the raw text is kept for extraction.
        val lower = stripPoliteness(raw.lowercase())
        val parsedAlarm = AlarmTimeParser.parse(raw, nowMillis)
        val parsedWhatsAppMessage = parseWhatsAppMessage(raw)

        val setVolume = parseSetVolumePercent(lower, raw)
        val setBrightness = parseSetBrightnessPercent(lower, raw)
        return when {
            setVolume != null -> setVolume
            setBrightness != null -> setBrightness
            // Volume (English / Bengali / Hindi phrases)
            containsAny(lower, "increase volume", "volume up", "louder", "raise volume", "turn up the volume", "turn the volume up", "sound up", "ভলিউম বাড়াও", "ভলিউম বাড়িয়ে দাও", "ভলিউম একটু বাড়াও", "আওয়াজ বাড়াও", "সাউন্ড বাড়াও", "সাউন্ড বাড়িয়ে দাও", "শব্দ বাড়াও", "শব্দ বাড়িয়ে দাও", "জোরে করো", "आवाज़ बढ़ाओ", "आवाज़ तेज करो", "वॉल्यूम बढ़ाओ", "volume barhao", "volume barao", "sound barhao", "awaz barhao") ->
                AssistantIntent.IncreaseVolume
            containsAny(lower, "decrease volume", "volume down", "quieter", "lower volume", "turn down the volume", "turn the volume down", "sound down", "ভলিউম কমাও", "ভলিউম কমিয়ে দাও", "ভলিউম একটু কমাও", "আওয়াজ কমাও", "সাউন্ড কমাও", "সাউন্ড কমিয়ে দাও", "শব্দ কমাও", "শব্দ কমিয়ে দাও", "আস্তে করো", "आवाज़ कम करो", "आवाज़ धीमी करो", "वॉल्यूम कम करो", "धीरे करो", "volume komao", "sound komao", "awaz komao") ->
                AssistantIntent.DecreaseVolume
            containsAny(lower, "mute volume", "mute media", "silence media", "mute sound", "মিউট করো", "साउंड बंद करो") ->
                AssistantIntent.MuteMedia

            // Brightness
            containsAny(lower, "increase brightness", "brightness up", "brighter", "raise brightness", "screen brighter", "ব্রাইটনেস বাড়াও", "ব্রাইটনেস বাড়িয়ে দাও", "স্ক্রিনের আলো বাড়াও", "স্ক্রিনের আলো বাড়িয়ে দাও", "ডিসপ্লের আলো বাড়াও", "আলো বাড়াও", "স্ক্রিন উজ্জ্বল করো", "स्क्रीन तेज करो", "brightness barhao", "screen light barhao") ->
                AssistantIntent.IncreaseBrightness
            containsAny(lower, "decrease brightness", "brightness down", "dim screen", "lower brightness", "screen dimmer", "ব্রাইটনেস কমাও", "ব্রাইটনেস কমিয়ে দাও", "স্ক্রিনের আলো কমাও", "স্ক্রিনের আলো কমিয়ে দাও", "ডিসপ্লের আলো কমাও", "আলো কমাও", "স্ক্রিন অন্ধকার করো", "स्क्रीन धीमी करो", "brightness komao", "screen light komao") ->
                AssistantIntent.DecreaseBrightness

            // Flashlight
            containsAny(lower, "turn on flashlight", "flashlight on", "torch on", "light on", "flash on", "switch on the flashlight", "turn the flashlight on", "switch on flashlight", "turn the torch on", "turn on the light", "torch on koro", "light on koro", "flashlight on koro", "টর্চ অন", "টর্চ চালু", "টর্চ জ্বালাও", "টর্চ জ্বালিয়ে দাও", "লাইট অন করো", "লাইট চালু করো", "লাইট জ্বালাও", "ফোনের লাইট চালু করো", "ফ্ল্যাশ অন করো", "ফ্ল্যাশলাইট অন", "ফ্ল্যাশলাইট চালু", "फ्लैशलाइट चालू", "फ्लैशलाइट ऑन") ->
                AssistantIntent.Flashlight(true)
            containsAny(lower, "turn off flashlight", "flashlight off", "torch off", "light off", "flash off", "switch off the flashlight", "turn the flashlight off", "turn off the light", "torch off koro", "light off koro", "flashlight off koro", "টর্চ অফ", "টর্চ বন্ধ", "টর্চ নিভাও", "লাইট অফ করো", "লাইট বন্ধ করো", "লাইট নিভাও", "ফোনের লাইট বন্ধ করো", "ফ্ল্যাশ অফ করো", "ফ্ল্যাশলাইট অফ", "ফ্ল্যাশলাইট বন্ধ", "फ्लैशलाइट बंद", "फ्लैशलाइट ऑफ") ->
                AssistantIntent.Flashlight(false)

            // Battery
            containsAny(lower, "battery status", "battery level", "check battery", "how much battery", "battery percentage", "ব্যাটারি কত", "ব্যাটারি কত আছে", "बैटरी कितनी", "बैटरी चार्ज") ->
                AssistantIntent.BatteryStatus

            // Connectivity status (real device state readout)
            containsAny(lower, "wifi status", "wi-fi status", "bluetooth status", "connectivity status", "check wifi", "check bluetooth", "ওয়াইফাই স্ট্যাটাস", "ব্লুটুথ স্ট্যাটাস", "वाईफाई स्टेटस", "ब्लूटूथ स्टेटस") ->
                AssistantIntent.ConnectivityStatus

            // Notification reading (existing authorized listener only; never requests new access)
            containsAny(
                lower,
                "read my notifications", "read notifications", "check notifications",
                "any notifications", "what notifications",
                "নোটিফিকেশন পড়ো", "নোটিফিকেশন দেখাও", "নোটিফিকেশন বলো",
                "नोटिफिकेशन पढ़ो", "नोटिफिकेशन दिखाओ", "नोटिफिकेशन बताओ"
            ) -> AssistantIntent.ReadNotifications

            // Settings Panels (Android 10+ compliant)
            containsAny(lower, "wifi settings", "open wifi", "wi-fi settings", "wifi open", "ওয়াইফাই সেটিংস", "ওয়াইফাই খোলো", "वाईफाई सेटिंग्स") ->
                AssistantIntent.OpenWifiSettings
            containsAny(lower, "bluetooth settings", "open bluetooth", "ব্লুটুথ সেটিংস", "ব্লুটুথ খোলো", "ब्लूटूथ सेटिंग्स") ->
                AssistantIntent.OpenBluetoothSettings

            // Background command mode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অন", "ব্যাকগ্রাউন্ডে চলো", "পেছনে থেকে শুনো", "background mode on", "keep listening in background", "always listen", "শুনতে থাকো", "सुनते रहो") ->
                AssistantIntent.EnableBackgroundMode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অফ", "ব্যাকগ্রাউন্ড বন্ধ", "background mode off", "stop listening in background", "শোনা বন্ধ করো", "सुनना बंद करो") ->
                AssistantIntent.DisableBackgroundMode

            // YouTube Voice Search & App
            lower.startsWith("search youtube for ") ->
                AssistantIntent.SearchYouTube(raw.substringAfter("for ", "").trim())
            lower.startsWith("play ") && " on youtube" in lower ->
                AssistantIntent.SearchYouTube(raw.substringAfter(" ", "").substringBeforeLast(" on youtube", "").trim())
            containsAny(lower, "open youtube", "open youtube app", "youtube open", "youtube kholo", "youtube open koro", "ওপেন ইউটিউব", "youtube ওপেন করো", "ইউটিউব খোলো", "ইউটিউব খুলে দাও", "ইউটিউব ওপেন", "ইউটিউব ওপেন করো", "ইউটিউব ওপেন করে দাও", "ইউটিউব চালু করো", "ইউটিউব চালু করে দাও", "यूट्यूब खोलो", "यूट्यूब चलाओ") ->
                AssistantIntent.OpenYouTube

            // Media controls
            containsAny(lower, "pause video", "pause music", "play music", "resume playback", "play audio", "resume music", "গান চালাও", "गाना चलाओ") ->
                AssistantIntent.MediaPlayPause
            containsAny(lower, "next video", "next track", "skip track", "next song", "পরের গান", "अगला गाना") ->
                AssistantIntent.MediaNext

            // Instagram
            containsAny(lower, "open reels", "instagram reels", "রেলসে যাও", "রেলস খোলো", "রিলস খোলো", "ইনস্টাগ্রাম রেলস", "रील्स") ->
                AssistantIntent.OpenInstagramReels
            containsAny(lower, "open instagram", "ইনস্টাগ্রাম খোলো", "ইনস্টাগ্রাম ওপেন করো", "इंस्टाग्राम खोलो") ->
                AssistantIntent.OpenInstagram

            // Common apps (deterministic, safe)
            containsAny(lower, "open facebook", "open facebook app", "facebook open", "facebook kholo", "facebook open koro", "ওপেন ফেসবুক", "ফেসবুক খোলো", "ফেসবুক খুলে দাও", "ফেসবুক ওপেন", "ফেসবুক ওপেন করো", "ফেসবুক ওপেন করে দাও", "ফেসবুক অ্যাপ খোলো", "ফেসবুক চালু করো") ->
                AssistantIntent.LaunchAppByName("Facebook")
            containsAny(lower, "open whatsapp", "open whatsapp app", "whatsapp open", "whatsapp kholo", "whatsapp open koro", "ওপেন হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ খোলো", "হোয়াটসঅ্যাপ খুলে দাও", "হোয়াটসঅ্যাপ ওপেন করো", "হোয়াটসঅ্যাপ চালু করো", "व्हाट्सएप खोलो") ->
                AssistantIntent.LaunchAppByName("WhatsApp")
            containsAny(lower, "open chrome", "open chrome app", "chrome open", "chrome kholo", "ক্রোম খোলো", "ক্রোম খুলে দাও", "ক্রোম ওপেন করো", "open browser", "ব্রাউজার খোলো", "ব্রাউজার খুলে দাও") ->
                AssistantIntent.LaunchAppByName("Chrome")
            containsAny(lower, "open camera", "open camera app", "camera open", "camera kholo", "ক্যামেরা খোলো", "ক্যামেরা খুলে দাও", "ক্যামেরা ওপেন করো", "कैमरा खोलो") ->
                AssistantIntent.LaunchAppByName("Camera")
            containsAny(lower, "open settings", "open settings app", "settings open", "settings kholo", "settings open koro", "সেটিংস খোলো", "সেটিংস খুলে দাও", "সেটিংস ওপেন", "সেটিংস ওপেন করো", "ওপেন সেটিংস", "সেটিংসে যাও", "সেটিংস এ যাও", "सेटिंग्स खोलो") ->
                AssistantIntent.LaunchAppByName("Settings")
            (lower == "open maps" || lower == "google maps" || containsAny(lower, "ম্যাপস খোলো", "ম্যাপ খোলো", "ম্যাপস খুলে দাও", "ম্যাপে যাও", "गूगल मैप्स खोलो")) ->
                AssistantIntent.LaunchAppByName("Maps")
            containsAny(lower, "open gmail", "gmail open", "জিমেইল খোলো", "জিমেইল ওপেন করো") ->
                AssistantIntent.LaunchAppByName("Gmail")

            // Accessibility actions (only active when user explicitly enables Accessibility Service)
            containsAny(lower, "take screenshot", "capture screen", "স্ক্রিনশট নাও") ->
                AssistantIntent.TakeScreenshot
            containsAny(lower, "power menu", "open power dialog") ->
                AssistantIntent.OpenPowerMenu
            containsAny(lower, "scroll down", "scroll forward", "নিচে স্ক্রল করো", "নিচে নামো", "नीचे स्क्रॉल करो") ->
                AssistantIntent.AccessibilityScrollDown
            containsAny(lower, "scroll up", "scroll back up", "উপরে স্ক্রল করো", "উপরে যাও", "ऊपर स्क्रॉल करो") ->
                AssistantIntent.AccessibilityScrollUp
            containsAny(lower, "go back", "navigate back", "পেছনে যাও", "ফিরে যাও", "वापस जाओ") ->
                AssistantIntent.AccessibilityBack
            containsAny(lower, "go home", "home screen", "হোমে যাও", "होम जाओ") ->
                AssistantIntent.AccessibilityHome
            containsAny(lower, "read screen", "read what's on screen", "what's on my screen", "what is on screen", "read visible text", "স্ক্রিনে কী লেখা আছে", "পড়ে শোনাও", "स्क्रीन पढ़ो") ->
                AssistantIntent.AccessibilityReadScreen
            containsAny(lower, "swipe left", "বামে সোয়াইপ", "बाएं स्वाइप") -> AssistantIntent.AccessibilitySwipe("left")
            containsAny(lower, "swipe right", "ডানে সোয়াইপ", "दाएं स्वाइप") -> AssistantIntent.AccessibilitySwipe("right")
            containsAny(lower, "swipe up", "উপরে সোয়াইপ", "ऊपर स्वाइप") -> AssistantIntent.AccessibilitySwipe("up")
            containsAny(lower, "swipe down", "নিচে সোয়াইপ", "नीचे स्वाइप") -> AssistantIntent.AccessibilitySwipe("down")
            containsAny(lower, "scroll left", "বামে স্ক্রল", "बाएं स्क्रॉल") -> AssistantIntent.AccessibilitySwipe("left")
            containsAny(lower, "scroll right", "ডানে স্ক্রল", "दाएं स्क्रॉल") -> AssistantIntent.AccessibilitySwipe("right")
            lower.startsWith("type this text:") || lower.startsWith("type text:") || lower.startsWith("টাইপ করো:") || lower.startsWith("लिखो:") -> {
                val text = raw.substringAfter(":").trim()
                if (text.isNotBlank()) AssistantIntent.AccessibilityTypeText(text) else AssistantIntent.None
            }
            lower.startsWith("long press ") || lower.startsWith("লং প্রেস ") || lower.startsWith("দীর্ঘ চাপ ") ||
                lower.startsWith("लॉन्ग प्रेस ") || lower.startsWith("लंबा दबाओ ") -> {
                val target = raw.substringAfter(" ").substringAfter(" ").trim()
                    .removeSuffix(" button").removeSuffix(" বাটনে").removeSuffix(" বাটন").trim()
                val t = target.lowercase()
                val blocked = listOf("to pay", "pay", "send", "delete", "buy", "purchase")
                if (target.isBlank() || blocked.any { t == it || t.startsWith("$it ") }) AssistantIntent.None
                else AssistantIntent.AccessibilityLongPressText(target)
            }
            lower.startsWith("find ") -> {
                val query = raw.substringAfter(" ").trim()
                    .removeSuffix(" on screen").removeSuffix(" on this screen").trim()
                if (query.isNotBlank()) AssistantIntent.AccessibilityFindText(query) else AssistantIntent.None
            }
            lower.startsWith("খুঁজে বের করো ") || lower.startsWith("খোঁজো ") ||
                lower.startsWith("ढूंढो ") || lower.startsWith("खोजो ") -> {
                val query = when {
                    lower.startsWith("খুঁজে বের করো ") -> raw.substringAfter("খুঁজে বের করো ")
                    lower.startsWith("খোঁজো ") -> raw.substringAfter("খোঁজো ")
                    lower.startsWith("ढूंढो ") -> raw.substringAfter("ढूंढो ")
                    else -> raw.substringAfter("खोजो ")
                }.removeSuffix(" স্ক্রিনে").removeSuffix(" इस स्क्रीन पर").trim()
                if (query.isNotBlank()) AssistantIntent.AccessibilityFindText(query) else AssistantIntent.None
            }
            lower.startsWith("tap ") || lower.startsWith("press ") || lower.startsWith("click ") -> {
                val target = raw.substringAfter(" ").trim()
                    .removeSuffix(" button").trim()
                val t = target.lowercase()
                val blocked = listOf("to pay", "pay", "send", "delete", "buy", "purchase")
                if (target.isBlank() || blocked.any { t == it || t.startsWith("$it ") }) AssistantIntent.None
                else AssistantIntent.AccessibilityTapText(target)
            }
            lower.endsWith(" এ ক্লিক করো") || lower.endsWith("-এ ক্লিক করো") || lower.endsWith(" ক্লিক করো") -> {
                val target = raw.replace(Regex("""[- ]?এ?\s*ক্লিক করো\s*$""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""^.*?[- ]এর\s+""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("[- ]এ$", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .removeSuffix(" button")
                    .removeSuffix(" বাটনে")
                    .removeSuffix(" বাটন")
                    .removeSuffix(" বোতামে")
                    .removeSuffix(" বোতাম")
                    .trim()
                val t = target.lowercase()
                val blocked = listOf("to pay", "pay", "send", "delete", "buy", "purchase")
                if (target.isBlank() || blocked.any { t == it || t.startsWith("$it ") }) AssistantIntent.None
                else AssistantIntent.AccessibilityTapText(target)
            }
            lower.startsWith("চাপ দাও ") || lower.startsWith("ট্যাপ করো ") ||
                lower.startsWith("टैप करो ") || lower.startsWith("क्लिक करो ") -> {
                val target = raw.substringAfter(" ").substringAfter(" ").trim()
                    .removeSuffix(" button").removeSuffix(" বাটনে").removeSuffix(" বাটন").trim()
                val t = target.lowercase()
                val blocked = listOf("to pay", "pay", "send", "delete", "buy", "purchase")
                if (target.isBlank() || blocked.any { t == it || t.startsWith("$it ") }) AssistantIntent.None
                else AssistantIntent.AccessibilityTapText(target)
            }
            (lower.endsWith(" চাপ দাও") || lower.endsWith(" এ চাপ দাও") || lower.endsWith(" বাটনে চাপ দাও")) -> {
                val target = raw.removeSuffix(" চাপ দাও").removeSuffix(" এ চাপ দাও").removeSuffix(" বাটনে চাপ দাও")
                    .removeSuffix(" বাটনে").removeSuffix(" বাটন").trim()
                if (target.isNotBlank()) AssistantIntent.AccessibilityTapText(target) else AssistantIntent.None
            }

            // Email (explicit compose intent only; never claims sent)
            lower.startsWith("email to ") || lower.startsWith("send email to ") || lower.startsWith("compose email to ") || lower.startsWith("send mail to ") -> {
                val rest = raw.substringAfter(" to ", missingDelimiterValue = "").trim()
                val to = rest.substringBefore(" subject ", missingDelimiterValue = rest).substringBefore(" body ", missingDelimiterValue = rest.substringBefore(" subject ", missingDelimiterValue = rest)).trim()
                val subject = if (" subject " in lower) {
                    val afterSubject = raw.substringAfter(" subject ", missingDelimiterValue = "")
                    if (" body " in lower) afterSubject.substringBefore(" body ", missingDelimiterValue = afterSubject).trim() else afterSubject.trim()
                } else ""
                val body = if (" body " in lower) raw.substringAfter(" body ", missingDelimiterValue = "").trim() else ""
                if (to.isNotBlank() && to.any { it.isLetterOrDigit() }) {
                    AssistantIntent.EmailConfirm(to = to, subject = subject, body = body)
                } else AssistantIntent.None
            }
            (lower.startsWith("ইমেইল ") || lower.startsWith("ইমেল ")) && (lower.contains("কে") || ":" in raw) -> {
                val to = raw.substringAfter(" ").substringBefore(" কে ").substringBefore(":").trim()
                val subject = if (" বিষয় " in raw) raw.substringAfter(" বিষয় ", missingDelimiterValue = "").substringBefore(" বার্তা ", missingDelimiterValue = raw.substringAfter(" বিষয় ", missingDelimiterValue = "")).trim() else ""
                val body = if (" বার্তা " in raw) raw.substringAfter(" বার্তা ", missingDelimiterValue = "").trim() else raw.substringAfter(":", missingDelimiterValue = "").trim()
                if (to.isNotBlank() && (subject.isNotBlank() || body.isNotBlank() || to.contains("@"))) AssistantIntent.EmailConfirm(to = to, subject = subject, body = body) else AssistantIntent.None
            }
            (lower.startsWith("ईमेल ")) && (lower.contains("को") || ":" in raw) -> {
                val to = raw.substringAfter(" ").substringBefore(" को ").substringBefore(":").trim()
                val subject = if (" विषय " in raw) raw.substringAfter(" विषय ", missingDelimiterValue = "").substringBefore(" संदेश ", missingDelimiterValue = raw.substringAfter(" विषय ", missingDelimiterValue = "")).trim() else ""
                val body = if (" संदेश " in raw) raw.substringAfter(" संदेश ", missingDelimiterValue = "").trim() else raw.substringAfter(":", missingDelimiterValue = "").trim()
                if (to.isNotBlank() && (subject.isNotBlank() || body.isNotBlank() || to.contains("@"))) AssistantIntent.EmailConfirm(to = to, subject = subject, body = body) else AssistantIntent.None
            }

            // Maps / navigation (opens maps app; does not claim navigation started)
            lower.startsWith("start navigation to ") -> {
                val dest = raw.substringAfter(" to ", missingDelimiterValue = "").trim()
                if (dest.isNotBlank()) AssistantIntent.NavigateTo(dest, startNavigation = true) else AssistantIntent.None
            }
            lower.startsWith("navigate to ") || lower.startsWith("directions to ") || lower.startsWith("take me to ") || lower.startsWith("open maps for ") || lower.startsWith("open maps to ") -> {
                val dest = raw.substringAfter(" to ", missingDelimiterValue = "").ifBlank { raw.substringAfter(" for ", missingDelimiterValue = "") }.trim()
                if (dest.isNotBlank()) AssistantIntent.NavigateTo(dest) else AssistantIntent.None
            }
            lower.startsWith("নেভিগেট করো ") || lower.startsWith("রাস্তা দেখাও ") || lower.startsWith("ম্যাপে দেখাও ") -> {
                val dest = raw.substringAfter(" ", missingDelimiterValue = "").substringAfter(" ", missingDelimiterValue = "").trim()
                if (dest.isNotBlank()) AssistantIntent.NavigateTo(dest) else AssistantIntent.None
            }
            lower.startsWith("नेविगेट करो ") || lower.startsWith("रास्ता दिखाओ ") -> {
                val dest = raw.substringAfter(" ", missingDelimiterValue = "").substringAfter(" ", missingDelimiterValue = "").trim()
                if (dest.isNotBlank()) AssistantIntent.NavigateTo(dest) else AssistantIntent.None
            }

            // Calendar (opens calendar insert UI; does not silently create event)
            CalendarEventParser.parse(raw, nowMillis) != null -> {
                val parsed = CalendarEventParser.parse(raw, nowMillis)!!
                AssistantIntent.OpenCalendarCreate(
                    title = parsed.title,
                    startMillis = parsed.startMillis,
                    endMillis = parsed.endMillis,
                    location = parsed.location
                )
            }

            // Weather (real provider requires configuration; no fake data)
            lower == "weather" || lower == "what's the weather" || lower == "whats the weather" || lower == "check weather" || lower == "আবহাওয়া" || lower == "आज का मौसम" ->
                AssistantIntent.WeatherQuery()
            lower.startsWith("weather in ") || lower.startsWith("weather at ") || lower.startsWith("weather for ") || lower.startsWith("check weather in ") -> {
                val loc = when {
                    lower.startsWith("check weather in ") -> raw.substringAfter("weather in ", missingDelimiterValue = "").trim()
                    lower.startsWith("weather in ") -> raw.substringAfter("weather in ", missingDelimiterValue = "").trim()
                    lower.startsWith("weather at ") -> raw.substringAfter("weather at ", missingDelimiterValue = "").trim()
                    lower.startsWith("weather for ") -> raw.substringAfter("weather for ", missingDelimiterValue = "").trim()
                    else -> ""
                }
                if (loc.isNotBlank()) AssistantIntent.WeatherQuery(loc) else AssistantIntent.None
            }

            // Scanners & Notes
            containsAny(lower, "scan text", "open ocr", "read text from camera") ->
                AssistantIntent.OpenOcrScanner
            containsAny(lower, "scan qr", "qr scanner", "qr code") ->
                AssistantIntent.OpenQrScanner
            lower.startsWith("take a note:") || lower.startsWith("save note:") || lower.startsWith("take note:") ->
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
                AssistantIntent.CallContactConfirm(normalizeDigitsForTarget(raw.substringAfter("call ").trim()))
            lower.startsWith("dial ") && raw.length > 5 ->
                AssistantIntent.CallContactConfirm(normalizeDigitsForTarget(raw.substringAfter("dial ").trim()))
            lower.startsWith("ফোন করো ") || lower.startsWith("কল করো ") -> {
                val target = raw.substringAfter(" ").substringAfter(" ").trim()
                if (target.isNotBlank()) AssistantIntent.CallContactConfirm(normalizeDigitsForTarget(target)) else AssistantIntent.None
            }
            lower.startsWith("कॉल करो ") || lower.startsWith("फोन करो ") -> {
                val target = raw.substringAfter(" ").substringAfter(" ").trim()
                if (target.isNotBlank()) AssistantIntent.CallContactConfirm(normalizeDigitsForTarget(target)) else AssistantIntent.None
            }
            lower.startsWith("send sms to ") && ":" in raw -> {
                val target = raw.substringAfter("to ").substringBefore(":").trim()
                val body = raw.substringAfter(":").trim()
                if (target.isNotBlank() && body.isNotBlank() && !target.contains("@")) {
                    AssistantIntent.SendSmsConfirm(normalizeDigitsForTarget(target), body)
                } else AssistantIntent.None
            }
            lower.startsWith("sms to ") && ":" in raw -> {
                val target = raw.substringAfter("to ").substringBefore(":").trim()
                val body = raw.substringAfter(":").trim()
                if (target.isNotBlank() && body.isNotBlank() && !target.contains("@")) AssistantIntent.SendSmsConfirm(normalizeDigitsForTarget(target), body) else AssistantIntent.None
            }
            lower.startsWith("send a message to ") && (" saying " in lower || ":" in raw) -> {
                val target = if (" saying " in lower) raw.substringAfter(" to ", missingDelimiterValue = "").substringBefore(" saying ", missingDelimiterValue = "").trim()
                    else raw.substringAfter(" to ", missingDelimiterValue = "").substringBefore(":").trim()
                val body = if (" saying " in lower) raw.substringAfter(" saying ", missingDelimiterValue = "").trim() else raw.substringAfter(":").trim()
                if (target.isNotBlank() && body.isNotBlank() && !target.contains("@")) AssistantIntent.SendSmsConfirm(normalizeDigitsForTarget(target), body) else AssistantIntent.None
            }
            (lower.contains("কে মেসেজ পাঠাও") || lower.contains("কে এসএমএস পাঠাও")) && ":" in raw -> {
                val target = raw.substringBefore(" কে ").trim()
                val body = raw.substringAfter(":").trim()
                if (target.isNotBlank() && body.isNotBlank()) AssistantIntent.SendSmsConfirm(normalizeDigitsForTarget(target), body) else AssistantIntent.None
            }
            (lower.contains("को संदेश भेजो") || lower.contains("को मैसेज भेजो")) && ":" in raw -> {
                val target = raw.substringBefore(" को ").trim()
                val body = raw.substringAfter(":").trim()
                if (target.isNotBlank() && body.isNotBlank()) AssistantIntent.SendSmsConfirm(normalizeDigitsForTarget(target), body) else AssistantIntent.None
            }

            // Generic app launching
            lower.startsWith("open app ") && raw.length > 9 ->
                AssistantIntent.LaunchAppByName(raw.substringAfter("open app ").trim())
            lower.startsWith("launch app ") && raw.length > 11 ->
                AssistantIntent.LaunchAppByName(raw.substringAfter("launch app ").trim())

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
            single is AssistantIntent.EmailConfirm ||
            single is AssistantIntent.OpenCalendarCreate ||
            single is AssistantIntent.SaveNote ||
            single is AssistantIntent.SearchYouTube ||
            single is AssistantIntent.SetAlarm
        ) return listOf(single)

        val segments = sequenceSegments(raw)
        if (segments.size <= 1) return listOf(single)
        if (segments.size > MAX_SEQUENCE_STEPS) return listOf(AssistantIntent.None)
        val intents = segments.map { parse(it.text, nowMillis) }
        val merged = mergeAppNameFragments(raw, segments, intents, nowMillis)
        return if (merged.any { it == AssistantIntent.None }) listOf(AssistantIntent.None) else merged
    }

    /** One piece of a command sequence with its exact offsets in the input. */
    internal data class SequenceSegment(val text: String, val start: Int, val end: Int)

    /**
     * Splits the input while remembering exact source offsets, so a fragment can
     * later be merged back without guessing where it was in the text.
     */
    private fun sequenceSegments(raw: String): List<SequenceSegment> {
        val segments = mutableListOf<SequenceSegment>()
        var cursor = 0
        var separators = 0
        for (match in SEQUENCE_SEPARATOR.findAll(raw)) {
            if (separators >= MAX_SEQUENCE_STEPS) break
            addSegment(segments, raw, cursor, match.range.first)
            cursor = match.range.last + 1
            separators++
        }
        addSegment(segments, raw, cursor, raw.length)
        return segments
    }

    private fun addSegment(out: MutableList<SequenceSegment>, raw: String, from: Int, to: Int) {
        if (to <= from) return
        val piece = raw.substring(from, to)
        val text = piece.trim()
        if (text.isEmpty()) return
        val leading = piece.length - piece.trimStart().length
        val start = from + leading
        out += SequenceSegment(text, start, start + text.length)
    }

    /**
     * A connector can be part of a multi-word app name ("open app Notes and Notes").
     * Fragments after an app launch are merged back only while they are not
     * commands themselves, so real sequences ("open app YouTube and increase
     * volume") stay split. The merged span is the exact source range, which keeps
     * connector words and repeated tokens intact.
     */
    private fun mergeAppNameFragments(
        raw: String,
        segments: List<SequenceSegment>,
        intents: List<AssistantIntent>,
        nowMillis: Long
    ): List<AssistantIntent> {
        if (segments.size != intents.size) return intents
        val result = mutableListOf<AssistantIntent>()
        var index = 0
        while (index < segments.size) {
            val intent = intents[index]
            if (intent !is AssistantIntent.LaunchAppByName) {
                result += intent
                index++
                continue
            }
            var next = index + 1
            while (next < segments.size && intents[next] == AssistantIntent.None) next++
            result += if (next > index + 1) {
                parse(raw.substring(segments[index].start, segments[next - 1].end), nowMillis)
            } else {
                intent
            }
            index = next
        }
        return result
    }

    private fun normalizeDigitsForTarget(input: String): String = buildString(input.length) {
        input.forEach { c ->
            when (c) {
                in '০'..'৯' -> append('0' + (c - '০'))
                in '०'..'९' -> append('0' + (c - '०'))
                else -> append(c)
            }
        }
    }.trim()

    private fun parseWhatsAppMessage(raw: String): AssistantIntent.WhatsAppMessageConfirm? {
        val patterns = listOf(
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s*:\\s*(.+)$"),
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s+(?:saying|with text|message is)\\s+(.+)$"),
            Regex("^(?:হোয়াটসঅ্যাপে|হোয়াটসাপে|হোয়াটসঅ্যাপে)\\s*(.+?)\\s*(?:কে|র কাছে)\\s*(?:মেসেজ|বার্তা)\\s*পাঠাও\\s*[:：]\\s*(.+)$"),
            Regex("^(?:হোয়াটসঅ্যাপে|হোয়াটসাপে|হোয়াটসঅ্যাপে)\\s*(.+?)\\s*(?:কে|র কাছে)\\s*(.+?)\\s*বলে\\s*(?:মেসেজ|বার্তা)\\s*পাঠাও$"),
            Regex("(?i)^whatsapp\\s+(.+?)\\s*:\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+message\\s+to\\s+(.+?)\\s*:\\s*(.+)$"),
            Regex("^व्हाट्सएप\\s+पर\\s+(.+?)\\s+को\\s+(.+?)\\s+(?:भेजो|संदेश भेजो|मैसेज भेजो)$"),
            Regex("^व्हाट्सएप\\s+(.+?)\\s+को\\s*[:：]\\s*(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(raw) ?: continue
            val target = normalizeDigitsForTarget(match.groupValues[1].trim())
            val body = match.groupValues[2].trim()
            if (target.isNotBlank() && body.isNotBlank()) {
                return AssistantIntent.WhatsAppMessageConfirm(target = target, body = body)
            }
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

    /**
     * Removes leading politeness/address tokens only. It never changes the rest
     * of the sentence, so an ordinary chat message still falls through to the AI.
     */
    private fun stripPoliteness(text: String): String {
        var result = text.trim()
        val prefixes = listOf(
            "hey jarvis", "okay jarvis", "ok jarvis", "jarvis",
            "please", "can you", "could you", "would you", "will you",
            "kindly", "hey",
            "দয়া করে", "প্লিজ", "একটু", "জার্ভিস",
            "कृपया", "प्लीज़", "ज़रा", "जार्विस"
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in prefixes) {
                if (result.startsWith("$prefix ")) {
                    result = result.removePrefix("$prefix ").trimStart()
                    changed = true
                }
            }
        }
        return result
    }

    private fun normalizeDigits(input: String): String = buildString(input.length) {
        input.forEach { c ->
            when (c) {
                in '০'..'৯' -> append('0' + (c - '০'))
                in '०'..'९' -> append('0' + (c - '०'))
                else -> append(c)
            }
        }
    }

    private fun parseSetVolumePercent(lower: String, raw: String): AssistantIntent? {
        val hasVolume = listOf("volume", "ভলিউম", "আওয়াজ", "साउंड", "वॉल्यूम", "आवाज़").any { it in lower }
        if (!hasVolume) return null
        if (listOf("increase", "decrease", "up", "down", "louder", "quieter", "mute", "বাড়াও", "কমাও", "बढ़ाओ", "कम").any { it in lower }) return null
        val normalized = normalizeDigits(lower)
        val percent = Regex("""(\d{1,3})\s*(%|percent|শতাংশ)?""").find(normalized)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (percent !in 0..100) return null
        val stream = when {
            listOf("ring", "রিং", "रिंग").any { it in lower } -> "ring"
            listOf("notification", "নোটিফিকেশন", "नोटिफिकेशन").any { it in lower } -> "notification"
            listOf("alarm", "অ্যালার্ম", "एलार्म", "अलार्म").any { it in lower } -> "alarm"
            else -> "media"
        }
        val explicit = listOf("set", "percent", "%", "শতাংশ", "करो", "করো", "to ").any { it in lower } || Regex("""volume\s*(to\s*)?\d{1,3}""").containsMatchIn(normalized) || Regex("""\d{1,3}\s*(%|percent|শতাংশ)""").containsMatchIn(normalized)
        if (!explicit) return null
        return AssistantIntent.SetVolumePercent(percent, stream)
    }

    private fun parseSetBrightnessPercent(lower: String, raw: String): AssistantIntent? {
        val hasBrightness = listOf("brightness", "ব্রাইটনেস", "उजाला", "ब्राइटनेस").any { it in lower }
        if (!hasBrightness) return null
        val normalized = normalizeDigits(lower)
        val percent = Regex("""(\d{1,3})\s*(%|percent|শতাংশ)?""").find(normalized)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (percent !in 0..100) return null
        val explicit = listOf("set", "percent", "%", "শতাংশ", "करो", "করো").any { it in lower } || Regex("""brightness\s*(to\s*)?\d{1,3}""").containsMatchIn(normalized) || Regex("""\d{1,3}\s*(%|percent|শতাংশ)""").containsMatchIn(normalized)
        if (!explicit) return null
        return AssistantIntent.SetBrightnessPercent(percent)
    }

    private const val MAX_SEQUENCE_STEPS = 5

    /**
     * Command boundaries for EN / BN / HI sequences. Longer connectors are listed
     * before shorter ones so "और फिर" wins over "और", and "and then" over "and".
     */
    private val SEQUENCE_SEPARATOR = Regex(
        "(?i)\\s*(?:,?\\s+and then\\s+|,?\\s+then\\s+|,?\\s+and\\s+|[,;]\\s*" +
            "|\\s+তারপর\\s+|\\s+এরপর\\s+|\\s+এবং\\s+" +
            "|\\s+और\\s+फिर\\s+|\\s+फिर\\s+|\\s+और\\s+)\\s*"
    )
}
