package com.jarvisai.assistant.automation

import android.content.Context
import android.content.Intent
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import com.jarvisai.assistant.domain.PersonalizationReply
import com.jarvisai.assistant.domain.PersonalizationSettings
import com.jarvisai.assistant.presentation.MainActivity
import com.jarvisai.assistant.security.PersonalizationStore
import com.jarvisai.assistant.voice.VoiceOutputEngine
import kotlinx.coroutines.flow.first

/**
 * Executes allowlisted commands heard by the wake-word service while JARVIS is in the
 * background. It never parses raw AI output and never performs sensitive actions without the
 * existing confirmation screen.
 */
class BackgroundCommandDispatcher(
    private val context: Context,
    private val automationManager: PhoneAutomationManager,
    private val settingsStore: AppSettingsStore,
    private val voiceOutput: VoiceOutputEngine,
    private val personalizationStore: PersonalizationStore,
    private val productivityRepository: ProductivityRepository
) {

    suspend fun process(transcript: String) {
        val text = transcript.trim()
        if (text.isEmpty()) return

        val settings = settingsStore.settingsFlow.first()
        val personalization = personalizationStore.current()
        val intent = IntentParser.parse(text, System.currentTimeMillis())

        if (intent is AssistantIntent.SaveNote) {
            productivityRepository.saveNote("Voice Note", intent.content)
            speak("Saved your note: ${intent.content}", personalization, settings.language.code)
            return
        }

        if (intent is AssistantIntent.OpenOcrScanner || intent is AssistantIntent.OpenQrScanner) {
            speak("Open JARVIS to use the scanner.", personalization, settings.language.code)
            return
        }

        val outcome = automationManager.execute(intent)
        if (outcome.pendingConfirmation != null) {
            speak("Confirmation required. Opening JARVIS.", personalization, settings.language.code)
            openUi()
            return
        }

        if (intent == AssistantIntent.None || !outcome.success) {
            speak("Open JARVIS for that request.", personalization, settings.language.code)
            openUi()
            return
        }

        speak(outcome.message, personalization, settings.language.code)
    }

    private fun speak(
        message: String,
        personalization: PersonalizationSettings,
        languageCode: String
    ) {
        voiceOutput.speak(
            PersonalizationReply.decorate(message, personalization, languageCode)
        )
    }

    private fun openUi() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { context.startActivity(intent) }
    }
}
