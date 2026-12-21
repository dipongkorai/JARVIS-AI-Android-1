package com.jarvisai.assistant

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class IntentParserTest {

    @Test
    fun parsesMultilingualVolumeAndTorchCommands() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("increase volume"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("ভলিউম বাড়াও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("आवाज़ कम करो"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("turn on flashlight"))
        assertEquals(AssistantIntent.Flashlight(false), IntentParser.parse("টর্চ অফ"))
    }

    @Test
    fun parsesYouTubeVoiceSearchAndNotes() {
        val yt = IntentParser.parse("search youtube for orbital mechanics")
        assertTrue(yt is AssistantIntent.SearchYouTube)
        assertEquals("orbital mechanics", (yt as AssistantIntent.SearchYouTube).query)

        val note = IntentParser.parse("take a note: Review architecture docs")
        assertTrue(note is AssistantIntent.SaveNote)
        assertEquals("Review architecture docs", (note as AssistantIntent.SaveNote).content)
    }

    @Test
    fun gatesSensitiveCallAndSmsWithConfirmation() {
        val call = IntentParser.parse("call +15551234567")
        assertTrue(call is AssistantIntent.CallContactConfirm)
        assertEquals("+15551234567", (call as AssistantIntent.CallContactConfirm).target)

        val sms = IntentParser.parse("send sms to Alice: Running 10 minutes late")
        assertTrue(sms is AssistantIntent.SendSmsConfirm)
        assertEquals("Alice", (sms as AssistantIntent.SendSmsConfirm).recipient)
        assertEquals("Running 10 minutes late", sms.body)
    }

    @Test
    fun rejectsArbitraryUnallowlistedCommands() {
        assertEquals(AssistantIntent.None, IntentParser.parse("rm -rf /"))
        assertEquals(AssistantIntent.None, IntentParser.parse("transfer money to account"))
    }

    @Test
    fun parsesNewBengaliBackgroundAndReelsCommands() {
        assertEquals(AssistantIntent.EnableBackgroundMode, IntentParser.parse("ব্যাকগ্রাউন্ডে চলো"))
        assertEquals(AssistantIntent.DisableBackgroundMode, IntentParser.parse("ব্যাকগ্রাউন্ড বন্ধ"))
        assertEquals(AssistantIntent.OpenInstagramReels, IntentParser.parse("রেলসে যাও"))
        assertEquals(AssistantIntent.OpenInstagramReels, IntentParser.parse("instagram reels"))
    }

    @Test
    fun parsesWhatsAppVideoCallAndExtractsTarget() {
        val byNumber = IntentParser.parse("whatsapp video call 01712345678")
        assertTrue(byNumber is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("01712345678", (byNumber as AssistantIntent.WhatsAppVideoCallConfirm).target)

        val banglaNumber = IntentParser.parse("এই ভিডিও কল করো ভাই ০১৭১২৩৪৫৬৭৮ নাম্বারে")
        assertTrue(banglaNumber is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("01712345678", (banglaNumber as AssistantIntent.WhatsAppVideoCallConfirm).target)

        val byName = IntentParser.parse("ওয়াটসঅ্যাপ ভিডিও কল রাহুল")
        assertTrue(byName is AssistantIntent.WhatsAppVideoCallConfirm)
        assertEquals("রাহুল", (byName as AssistantIntent.WhatsAppVideoCallConfirm).target)
    }

    @Test
    fun parsesDatedBengaliAlarmWithFixedClock() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 27, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val parsed = IntentParser.parse("২৫ তারিখ সন্ধ্যা ৬:৩০ এলার্ম সেট করো", now)
        assertTrue(parsed is AssistantIntent.SetAlarm)
        val alarm = parsed as AssistantIntent.SetAlarm
        val calendar = Calendar.getInstance().apply { timeInMillis = alarm.triggerAtMillis }
        assertEquals(25, calendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(18, calendar.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, calendar.get(Calendar.MINUTE))
        assertTrue(alarm.hasExplicitDate)

        val tomorrow = IntentParser.parse("আগামীকাল সকাল ৭টা এলার্ম সেট করো", now)
        assertTrue(tomorrow is AssistantIntent.SetAlarm)
        val tomorrowCalendar = Calendar.getInstance().apply {
            timeInMillis = (tomorrow as AssistantIntent.SetAlarm).triggerAtMillis
        }
        assertEquals(28, tomorrowCalendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, tomorrowCalendar.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun stripsWakePhraseBeforeBackgroundExecution() {
        assertEquals("open YouTube", IntentParser.stripWakePhrase("Hey Jarvis, open YouTube", "Hey Jarvis"))
        assertEquals("রেলসে যাও", IntentParser.stripWakePhrase("Hey Jarvis রেলসে যাও", "Hey Jarvis"))
    }

    @Test
    fun parsesNotificationReadingInThreeLanguages() {
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("read my notifications"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("check notifications"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("নোটিফিকেশন পড়ো"))
        assertEquals(AssistantIntent.ReadNotifications, IntentParser.parse("नोटिफिकेशन पढ़ो"))
    }

    @Test
    fun politeRequestsAndSynonymsMapToTheSameIntent() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("please turn up the volume"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("could you turn the volume down"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("can you switch on the flashlight"))
        assertEquals(AssistantIntent.BatteryStatus, IntentParser.parse("hey jarvis how much battery"))
        assertEquals(AssistantIntent.ConnectivityStatus, IntentParser.parse("check wifi status"))
        assertEquals(AssistantIntent.ConnectivityStatus, IntentParser.parse("bluetooth status"))
        assertEquals(AssistantIntent.SetVolumePercent(50, "media"), IntentParser.parse("set media volume to 50 percent"))
        assertEquals(AssistantIntent.SetVolumePercent(30, "ring"), IntentParser.parse("ring volume 30 percent"))
        assertEquals(AssistantIntent.SetVolumePercent(40, "alarm"), IntentParser.parse("অ্যালার্মের ভলিউম ৪০ শতাংশ করো"))
        assertEquals(AssistantIntent.SetBrightnessPercent(60), IntentParser.parse("set brightness to 60%"))
        assertEquals(AssistantIntent.AccessibilityScrollDown, IntentParser.parse("scroll down"))
        assertEquals(AssistantIntent.AccessibilityScrollUp, IntentParser.parse("উপরে স্ক্রল করো"))
        assertEquals(AssistantIntent.AccessibilityBack, IntentParser.parse("go back"))
        assertEquals(AssistantIntent.AccessibilityReadScreen, IntentParser.parse("read what's on my screen"))
        assertEquals(AssistantIntent.AccessibilityTypeText("Hello"), IntentParser.parse("type this text: Hello"))
        assertEquals(AssistantIntent.AccessibilityTapText("Search"), IntentParser.parse("tap Search"))
        assertEquals(AssistantIntent.AccessibilityTapText("সার্চ"), IntentParser.parse("সার্চ বাটনে চাপ দাও"))
        assertEquals(AssistantIntent.None, IntentParser.parse("tap to pay"))
        assertEquals(AssistantIntent.AccessibilitySwipe("left"), IntentParser.parse("swipe left"))
        assertEquals(AssistantIntent.AccessibilitySwipe("down"), IntentParser.parse("নিচে সোয়াইপ করো"))
        assertEquals(AssistantIntent.AccessibilityLongPressText("Search"), IntentParser.parse("long press Search"))
        assertEquals(AssistantIntent.EmailConfirm("test@example.com", "Hello", "Body"), IntentParser.parse("email to test@example.com subject Hello body Body"))
        assertEquals(AssistantIntent.SendSmsConfirm("Rahul", "I will arrive soon"), IntentParser.parse("send a message to Rahul saying I will arrive soon"))
        assertEquals(AssistantIntent.WhatsAppMessageConfirm("Rahul", "I am coming"), IntentParser.parse("send a whatsapp message to Rahul saying I am coming"))
        assertEquals(AssistantIntent.CallContactConfirm("Rahul"), IntentParser.parse("কল করো Rahul"))
        assertEquals(AssistantIntent.SendSmsConfirm("Rahul", "আমি আসছি"), IntentParser.parse("Rahul কে মেসেজ পাঠাও: আমি আসছি"))
        assertEquals(AssistantIntent.CallContactConfirm("+8801712345678"), IntentParser.parse("call +৮৮০১৭১২৩৪৫৬৭৮"))
        assertEquals(AssistantIntent.WhatsAppMessageConfirm("Rahul", "আমি আসছি"), IntentParser.parse("হোয়াটসঅ্যাপে Rahul কে মেসেজ পাঠাও: আমি আসছি"))
        assertEquals(AssistantIntent.EmailConfirm("test@example.com", "Hello", "Body"), IntentParser.parse("send mail to test@example.com subject Hello body Body"))
        assertEquals(AssistantIntent.NavigateTo("Dhaka University"), IntentParser.parse("navigate to Dhaka University"))
        assertEquals(AssistantIntent.OpenCalendarCreate("team meeting"), IntentParser.parse("create calendar event team meeting"))
        assertEquals(AssistantIntent.WeatherQuery("Dhaka"), IntentParser.parse("weather in Dhaka"))
    }

    @Test
    fun communicationParserEdgeCasesInThreeLanguages() {
        // Bengali / Hindi recipients and bodies
        assertEquals(AssistantIntent.SendSmsConfirm("রাহুল", "আমি আসছি"), IntentParser.parse("রাহুল কে মেসেজ পাঠাও: আমি আসছি"))
        assertEquals(AssistantIntent.SendSmsConfirm("राहुल", "मैं आ रहा हूँ"), IntentParser.parse("राहुल को संदेश भेजो: मैं आ रहा हूँ"))
        // Bengali / Devanagari digits are normalized in call targets
        assertEquals(AssistantIntent.CallContactConfirm("+8801712345678"), IntentParser.parse("call +৮৮০১৭১২৩৪৫৬৭৮"))
        assertEquals(AssistantIntent.CallContactConfirm("01712345678"), IntentParser.parse("फोन करो ०१७१२३४५६७८"))
        // WhatsApp keeps its own path (not mistaken for SMS)
        assertEquals(
            AssistantIntent.WhatsAppMessageConfirm("রাহুল", "আমি আসছি"),
            IntentParser.parse("হোয়াটসঅ্যাপে রাহুল কে মেসেজ পাঠাও: আমি আসছি")
        )
        // Bengali / Hindi email with subject and body
        assertEquals(
            AssistantIntent.EmailConfirm("rahim@example.com", "Hello", "Body"),
            IntentParser.parse("ইমেইল rahim@example.com কে বিষয় Hello বার্তা Body")
        )
        assertEquals(
            AssistantIntent.EmailConfirm("rahim@example.com", "Hello", "Body"),
            IntentParser.parse("ईमेल rahim@example.com को विषय Hello संदेश Body")
        )
        // Malformed / incomplete commands are rejected instead of guessing
        assertEquals(AssistantIntent.None, IntentParser.parse("send sms to : hello"))
        assertEquals(AssistantIntent.None, IntentParser.parse("email to : subject nothing"))
        // Find-element commands never act, in three languages
        assertEquals(AssistantIntent.AccessibilityFindText("Search"), IntentParser.parse("find Search on screen"))
        assertEquals(AssistantIntent.AccessibilityFindText("Search"), IntentParser.parse("খুঁজে বের করো Search"))
        assertEquals(AssistantIntent.AccessibilityFindText("Search"), IntentParser.parse("ढूंढो Search"))
        // Hindi screen commands
        assertEquals(AssistantIntent.AccessibilityTapText("Search"), IntentParser.parse("टैप करो Search"))
        assertEquals(AssistantIntent.AccessibilityTapText("Search"), IntentParser.parse("क्लिक करो Search"))
        assertEquals(AssistantIntent.AccessibilityLongPressText("Search"), IntentParser.parse("लॉन्ग प्रेस Search"))
        assertEquals(AssistantIntent.AccessibilityReadScreen, IntentParser.parse("स्क्रीन पढ़ो"))
        assertEquals(AssistantIntent.AccessibilityScrollDown, IntentParser.parse("नीचे स्क्रॉल करो"))
    }

    @Test
    fun bengaliAndHindiVariationsAreUnderstood() {
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("দয়া করে আওয়াজ বাড়াও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("ভলিউম কমাও"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("कृपया आवाज़ तेज करो"))
        assertEquals(AssistantIntent.OpenWifiSettings, IntentParser.parse("ওয়াইফাই খোলো"))
        assertEquals(AssistantIntent.MediaPlayPause, IntentParser.parse("গান চালাও"))
    }

    @Test
    fun callConfirmationSurvivesDialSynonym() {
        assertTrue(IntentParser.parse("please dial Rahim") is AssistantIntent.CallContactConfirm)
        assertEquals("Rahim", (IntentParser.parse("dial Rahim") as AssistantIntent.CallContactConfirm).target)
    }

    @Test
    fun ordinaryConversationDoesNotTriggerDeviceActions() {
        assertEquals(AssistantIntent.None, IntentParser.parse("tell me a story about a flashlight"))
        assertEquals(AssistantIntent.None, IntentParser.parse("explain how volume works in physics"))
        assertEquals(AssistantIntent.None, IntentParser.parse("why is the battery so important for robots"))
    }

    @Test
    fun existingSensitiveFlowsStillParseWithConfirmation() {
        // T4 must not regress call/SMS/WhatsApp/ alarm parsing.
        assertTrue(IntentParser.parse("call Rahim") is AssistantIntent.CallContactConfirm)
        assertTrue(IntentParser.parse("send sms to Rahim: hello") is AssistantIntent.SendSmsConfirm)
        assertTrue(IntentParser.parse("open YouTube") == AssistantIntent.OpenYouTube)
    }

    @Test
    fun commonBengaliVoiceCommandsParse() {
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("ফ্ল্যাশলাইট অন করো"))
        assertEquals(AssistantIntent.Flashlight(false), IntentParser.parse("টর্চ বন্ধ করো"))
        assertEquals(AssistantIntent.OpenYouTube, IntentParser.parse("YouTube ওপেন করো"))
        assertEquals(AssistantIntent.LaunchAppByName("Facebook"), IntentParser.parse("ফেসবুক খোলো"))
        assertEquals(AssistantIntent.LaunchAppByName("Settings"), IntentParser.parse("সেটিংস ওপেন করো"))
        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("ভলিউম বাড়াও"))
        assertEquals(AssistantIntent.DecreaseBrightness, IntentParser.parse("ব্রাইটনেস কমাও"))
    }

    @Test
    fun clickCommandParsesTarget() {
        val intent = IntentParser.parse("Search এ ক্লিক করো")
        assertTrue(intent is AssistantIntent.AccessibilityTapText)
        assertEquals("Search", (intent as AssistantIntent.AccessibilityTapText).target)
    }

    @Test
    fun parsesNaturalBengaliAndTransliteratedDeviceCommands() {
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("লাইট অন করো"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("টর্চ জ্বালিয়ে দাও"))
        assertEquals(AssistantIntent.Flashlight(true), IntentParser.parse("light on koro"))
        assertEquals(AssistantIntent.Flashlight(false), IntentParser.parse("লাইট বন্ধ করো"))

        assertEquals(AssistantIntent.IncreaseVolume, IntentParser.parse("ভলিউম বাড়িয়ে দাও"))
        assertEquals(AssistantIntent.DecreaseVolume, IntentParser.parse("শব্দ কমিয়ে দাও"))
        assertEquals(AssistantIntent.IncreaseBrightness, IntentParser.parse("স্ক্রিনের আলো বাড়াও"))
        assertEquals(AssistantIntent.DecreaseBrightness, IntentParser.parse("ডিসপ্লের আলো কমাও"))
    }

    @Test
    fun parsesCommonAppLaunchPhrasesAndPreservesMapDestinations() {
        assertEquals(AssistantIntent.LaunchAppByName("Facebook"), IntentParser.parse("ফেসবুক খুলে দাও"))
        assertEquals(AssistantIntent.LaunchAppByName("Facebook"), IntentParser.parse("ওপেন ফেসবুক"))
        assertEquals(AssistantIntent.OpenYouTube, IntentParser.parse("ইউটিউব খুলে দাও"))
        assertEquals(AssistantIntent.LaunchAppByName("Settings"), IntentParser.parse("সেটিংসে যাও"))
        assertEquals(AssistantIntent.NavigateTo("Rangpur"), IntentParser.parse("open maps to Rangpur"))
        assertEquals(AssistantIntent.NavigateTo("Rangpur"), IntentParser.parse("open maps for Rangpur"))
    }

    @Test
    fun stripsBengaliButtonSuffixBeforeCreatingScreenTapTarget() {
        assertEquals(
            AssistantIntent.AccessibilityTapText("সার্চ"),
            IntentParser.parse("সার্চ বাটনে ক্লিক করো")
        )
        assertEquals(
            AssistantIntent.AccessibilityTapText("Search"),
            IntentParser.parse("Search button এ ক্লিক করো")
        )
    }

}
