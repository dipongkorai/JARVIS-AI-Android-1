package com.jarvisai.assistant

import com.jarvisai.assistant.voice.TtsCapability
import com.jarvisai.assistant.voice.VoiceDelivery
import com.jarvisai.assistant.voice.VoiceEnginePreference
import com.jarvisai.assistant.voice.VoiceRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRoutingTest {

    private val bengaliOffline = TtsCapability(
        languageCode = "bn-BD",
        languageAvailable = true,
        offlineVoiceAvailable = true,
        voiceName = "Bengali on-device"
    )
    private val bengaliNetworkOnly = TtsCapability(
        languageCode = "bn-BD",
        languageAvailable = true,
        onlineVoiceAvailable = true,
        voiceName = "Bengali network"
    )
    private val englishOffline = TtsCapability(
        languageCode = "en-US",
        languageAvailable = true,
        offlineVoiceAvailable = true
    )

    @Test
    fun systemEngineUsesOnDeviceBengaliVoiceWhenInstalled() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.SYSTEM_TTS,
            languageCode = "bn-BD",
            capability = bengaliOffline,
            hasElevenLabsKey = false,
            networkAvailable = false
        )
        assertEquals(VoiceDelivery.OFFLINE, route.delivery)
        assertEquals("bn-BD", route.useLanguageCode)
        assertFalse(route.usedFallback)
    }

    @Test
    fun networkOnlyBengaliVoiceIsNeverReportedAsOffline() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.SYSTEM_TTS,
            languageCode = "bn-BD",
            capability = bengaliNetworkOnly,
            hasElevenLabsKey = false,
            networkAvailable = true
        )
        assertEquals(VoiceDelivery.ONLINE, route.delivery)
        assertTrue(route.reason.contains("network voice"))
    }

    @Test
    fun elevenLabsIsOptionalAndFallsBackWhenKeyMissing() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.ELEVENLABS_PREMIUM,
            languageCode = "bn-BD",
            capability = bengaliOffline,
            hasElevenLabsKey = false,
            networkAvailable = false
        )
        assertEquals(VoiceDelivery.OFFLINE, route.delivery)
        assertTrue(route.usedFallback)
    }

    @Test
    fun onlineEngineFallsBackToAndroidWhenNetworkFails() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.ONLINE_TTS,
            languageCode = "hi-IN",
            capability = bengaliOffline.copy(languageCode = "hi-IN", languageAvailable = true),
            hasElevenLabsKey = false,
            networkAvailable = false
        )
        assertEquals(VoiceDelivery.OFFLINE, route.delivery)
        assertTrue(route.usedFallback)
    }

    @Test
    fun missingVoiceFallsBackToEnglishWhenNoNetwork() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.SYSTEM_TTS,
            languageCode = "bn-BD",
            capability = TtsCapability("bn-BD"),
            hasElevenLabsKey = false,
            networkAvailable = false,
            englishCapability = englishOffline
        )
        assertEquals(VoiceDelivery.OFFLINE, route.delivery)
        assertEquals("en-US", route.useLanguageCode)
        assertTrue(route.usedFallback)
    }

    @Test
    fun noVoiceAndNoNetworkReportsUnavailable() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.SYSTEM_TTS,
            languageCode = "bn-BD",
            capability = TtsCapability("bn-BD"),
            hasElevenLabsKey = false,
            networkAvailable = false
        )
        assertEquals(VoiceDelivery.NONE, route.delivery)
    }

    @Test
    fun elevenLabsToggleIsHonoredEvenWhenKeyExists() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.ELEVENLABS_PREMIUM,
            languageCode = "bn-BD",
            capability = bengaliOffline,
            hasElevenLabsKey = true,
            elevenLabsEnabled = false,
            networkAvailable = true
        )
        assertEquals(VoiceDelivery.OFFLINE, route.delivery)
        assertTrue(route.usedFallback)
        assertTrue(route.reason.contains("disabled", ignoreCase = true))
    }

    @Test
    fun networkOnlyVoiceWithoutNetworkIsNotReportedAsOnline() {
        val route = VoiceRouting.choose(
            preference = VoiceEnginePreference.SYSTEM_TTS,
            languageCode = "bn-BD",
            capability = bengaliNetworkOnly,
            hasElevenLabsKey = false,
            networkAvailable = false
        )
        assertEquals(VoiceDelivery.NONE, route.delivery)
        assertTrue(route.reason.contains("no network", ignoreCase = true))
    }

    @Test
    fun supportedLanguagesKeepTheirLocaleTags() {
        assertEquals("bn", VoiceRouting.shortLanguageCode("bn-BD"))
        assertEquals("hi", VoiceRouting.shortLanguageCode("hi-IN"))
        assertEquals("en", VoiceRouting.shortLanguageCode("en-US"))
    }
}
