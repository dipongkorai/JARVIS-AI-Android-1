package com.jarvisai.assistant

import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.voice.OnlineTtsClient
import com.jarvisai.assistant.voice.VoiceRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * S12.4 pure contracts: expanded online TTS endpoints pass through the shared
 * endpoint policy, and spoken replies follow detected script over preference.
 */
class VoiceSecurityS12Test {

    @Test
    fun onlineTtsExpandedHttpsEndpointIsAllowedForBengaliText() {
        val template = "https://tts.example.com/speak?lang={lang}&q={text}"
        val url = OnlineTtsClient.buildValidatedEndpointUrl(
            cleanText = "আমি একটা অ্যাপ বানাতে চাই",
            languageCode = "bn-BD",
            endpointTemplate = template
        )
        assertTrue(url.startsWith("https://tts.example.com/speak?lang=bn&q="))
        assertFalse(url.contains("আমি একটা"))
        assertFalse(url.contains("{lang}"))
        assertFalse(url.contains("{text}"))
    }

    @Test
    fun onlineTtsDefaultEndpointAndLoopbackHttpAreAllowed() {
        val defaultUrl = OnlineTtsClient.buildValidatedEndpointUrl(
            cleanText = "hello world",
            languageCode = "en-US",
            endpointTemplate = VoiceRouting.DEFAULT_ONLINE_ENDPOINT
        )
        assertTrue(defaultUrl.startsWith("https://translate.google.com/translate_tts"))
        assertTrue(defaultUrl.contains("tl=en"))

        val loopback = OnlineTtsClient.buildValidatedEndpointUrl(
            cleanText = "hello world",
            languageCode = "bn-BD",
            endpointTemplate = "http://127.0.0.1:8080/tts?lang={lang}&q={text}"
        )
        assertTrue(loopback.startsWith("http://127.0.0.1:8080/tts?lang=bn&q="))
        val localhost = OnlineTtsClient.buildValidatedEndpointUrl(
            cleanText = "hello",
            languageCode = "bn-BD",
            endpointTemplate = "http://localhost:8080/tts?lang={lang}&q={text}"
        )
        assertTrue(localhost.startsWith("http://localhost:8080/tts"))
    }

    @Test
    fun onlineTtsRejectsRemoteCleartextAndInvalidSchemesWithoutLeakingTextOrTemplate() {
        val secretText = "private-conversation-body"
        val remoteCleartext = runCatching {
            OnlineTtsClient.buildValidatedEndpointUrl(
                cleanText = secretText,
                languageCode = "bn-BD",
                endpointTemplate = "http://tts.example.com/speak?lang={lang}&q={text}"
            )
        }.exceptionOrNull()
        assertTrue(remoteCleartext is IllegalArgumentException)
        val message = remoteCleartext?.message.orEmpty()
        assertTrue(message.contains("Cleartext", ignoreCase = true))
        assertFalse("Error must not echo spoken text", message.contains(secretText))
        assertFalse("Error must not echo endpoint host", message.contains("tts.example.com"))
        assertFalse(message.contains("{text}"))

        val ftp = runCatching {
            OnlineTtsClient.buildValidatedEndpointUrl(
                cleanText = "hello",
                languageCode = "en-US",
                endpointTemplate = "ftp://tts.example.com/speak?q={text}"
            )
        }.exceptionOrNull()
        assertTrue(ftp is IllegalArgumentException)

        val fileScheme = runCatching {
            OnlineTtsClient.buildValidatedEndpointUrl(
                cleanText = "hello",
                languageCode = "en-US",
                endpointTemplate = "file:///data/local/tmp/tts.mp3?q={text}"
            )
        }.exceptionOrNull()
        assertTrue(fileScheme is IllegalArgumentException)

        val remoteHttpIp = runCatching {
            OnlineTtsClient.buildValidatedEndpointUrl(
                cleanText = "hello",
                languageCode = "en-US",
                endpointTemplate = "http://192.168.1.9:8080/tts?q={text}"
            )
        }.exceptionOrNull()
        assertTrue(remoteHttpIp is IllegalArgumentException)
    }

    @Test
    fun spokenReplyUsesDetectedScriptAndPreferenceFallback() {
        assertEquals(
            "bn-BD",
            VoiceRouting.speechLanguageCode("en-US", "আমি একটা অ্যান্ড্রয়েড অ্যাপ বানাতে চাই")
        )
        assertEquals(
            AssistantLanguage.BENGALI,
            VoiceRouting.speechLanguage("en-US", "আমি একটা অ্যান্ড্রয়েড অ্যাপ বানাতে চাই")
        )
        assertEquals(
            AssistantLanguage.BENGALI,
            VoiceRouting.speechLanguage("bn-BD", "Hello, how are you?")
        )
        assertEquals(
            AssistantLanguage.ENGLISH,
            VoiceRouting.speechLanguage("en-US", "Hello, how are you?")
        )
        assertEquals(
            AssistantLanguage.HINDI,
            VoiceRouting.speechLanguage("en-US", "मुझे एक ऐप बनाना है")
        )
        assertEquals(
            AssistantLanguage.BENGALI,
            VoiceRouting.speechLanguage("bn-BD", "ami ekta app banate chai")
        )
    }

    @Test
    fun diagnosticsAreHonestAboutUnwiredProactiveAndOfflineSpeechLimits() {
        val source = File(
            "src/main/java/com/jarvisai/assistant/ui/screens/ServiceDiagnosticsScreen.kt"
        ).readText()
        assertFalse(
            "Diagnostics must not claim the unwired proactive engine enforces policies",
            source.contains("Engine enforces quiet hours")
        )
        assertTrue(
            source.contains("not connected to a production trigger")
        )
        assertFalse(
            "Diagnostics must not claim old cross-provider fallback behavior",
            source.contains("Termux routes across discovered models on transient/unavailable errors")
        )
        assertTrue(source.contains("Failover before first token: configured providers only"))
        assertTrue(source.contains("Termux outage uses local fallback"))
        // Diagnostics rows truncate details at 140 chars; the honesty statements must fit.
        val proactiveDetail = "Preference: BALANCED. ProactiveEngine/SpeechDeliveryPlanner: not connected to a production trigger; no proactive messages are sent."
        assertTrue(proactiveDetail.length <= 140)
        val providerDetail = "Model: gpt-4o-mini. Failover before first token: configured providers only. Termux outage uses local fallback."
        assertTrue(providerDetail.length <= 140)
        assertTrue(source.contains("Not guaranteed"))
        assertTrue(source.contains("Offline speech output"))
        assertTrue(source.contains("ttsOfflineFallbackHint"))
    }
}
