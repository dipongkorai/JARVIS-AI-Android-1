package com.jarvisai.assistant.automation

import android.Manifest
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.app.PendingIntent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.jarvisai.assistant.JarvisApplication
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

    suspend fun process(transcript: String, ignoreUnknown: Boolean = false) {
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

        if (intent is AssistantIntent.WhatsAppMessageConfirm) {
            speak(
                "I found a WhatsApp message request. Please review the contact and exact message in JARVIS before I prepare it.",
                personalization,
                settings.language.code
            )
            openUi(intent.target, intent.body)
            notifyWhatsAppReview(intent.target, intent.body)
            return
        }

        if (intent is AssistantIntent.OpenOcrScanner || intent is AssistantIntent.OpenQrScanner) {
            speak("Open JARVIS to use the scanner.", personalization, settings.language.code)
            return
        }

        if (intent == AssistantIntent.None && ignoreUnknown) {
            speak("I did not catch a supported command. You can say Hey Jarvis to start again.", personalization, settings.language.code)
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

    private fun openUi(whatsAppTarget: String? = null, whatsAppBody: String? = null) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (whatsAppTarget != null && whatsAppBody != null) {
                putExtra(MainActivity.EXTRA_WHATSAPP_TARGET, whatsAppTarget)
                putExtra(MainActivity.EXTRA_WHATSAPP_BODY, whatsAppBody)
            }
        }
        runCatching { context.startActivity(intent) }
    }

    private fun notifyWhatsAppReview(target: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val open = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_WHATSAPP_TARGET, target)
            putExtra(MainActivity.EXTRA_WHATSAPP_BODY, body)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WHATSAPP_REVIEW_REQUEST,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            NotificationManagerCompat.from(context).notify(
                WHATSAPP_REVIEW_NOTIFICATION,
                NotificationCompat.Builder(context, JarvisApplication.CHANNEL_VOICE)
                    .setSmallIcon(com.jarvisai.assistant.R.drawable.ic_notification)
                    .setContentTitle("JARVIS · Review WhatsApp message")
                    .setContentText("Tap to check the recipient and message.")
                    .setContentIntent(pendingIntent)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }

    private companion object {
        const val WHATSAPP_REVIEW_REQUEST = 7621
        const val WHATSAPP_REVIEW_NOTIFICATION = 7622
    }
}
