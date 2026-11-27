package com.jarvisai.assistant.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import java.util.Locale

data class TtsVoiceOption(
    val name: String,
    val localeTag: String,
    val networkRequired: Boolean
) {
    val offline: Boolean get() = !networkRequired
}

/**
 * Inspects the *actual* installed TextToSpeech engine. We only report offline support when
 * a concrete voice for the locale exists and that voice does not require a network connection.
 */
class TtsVoiceInspector(private val context: Context) {

    fun isNetworkAvailable(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = manager.activeNetwork ?: return false
            val caps = manager.getNetworkCapabilities(network) ?: return false
            return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        @Suppress("DEPRECATION")
        return manager.activeNetworkInfo?.isConnected == true
    }

    fun inspect(language: AssistantLanguage, tts: TextToSpeech?): TtsCapability {
        if (tts == null) {
            return TtsCapability(
                languageCode = language.code,
                note = "Android TextToSpeech engine is not initialized."
            )
        }

        val locales = candidateLocales(language)
        val availability = locales.maxOfOrNull { safeAvailability(tts, it) }
            ?: TextToSpeech.LANG_NOT_SUPPORTED
        val languageAvailable = availability >= TextToSpeech.LANG_AVAILABLE

        val allVoices = runCatching { tts.voices?.toList().orEmpty() }.getOrElse { emptyList() }
        val matching = allVoices.filter { voice ->
            val voiceLang = voice.locale?.language.orEmpty()
            when (language) {
                AssistantLanguage.BENGALI -> voiceLang.equals("bn", ignoreCase = true)
                AssistantLanguage.HINDI -> voiceLang.equals("hi", ignoreCase = true)
                AssistantLanguage.ENGLISH -> voiceLang.equals("en", ignoreCase = true)
            }
        }
        val preferred = matching.maxWithOrNull(
            compareBy<Voice> { it.locale?.country.equals("BD", ignoreCase = true) }
                .thenBy { !it.isNetworkConnectionRequired }
        )

        val offlineVoice = preferred != null && !preferred.isNetworkConnectionRequired && languageAvailable
        val note = when {
            !languageAvailable ->
                "${language.nativeLabel} voice data is missing. Install a voice in system TTS settings."
            matching.isEmpty() ->
                "Engine reports the language but exposes no voice details; offline support cannot be confirmed."
            offlineVoice ->
                "On-device voice '${preferred?.name}' is installed for ${language.code}."
            else ->
                "Only network voices are installed for ${language.code}; speech will use the network."
        }

        return TtsCapability(
            languageCode = language.code,
            languageAvailable = languageAvailable,
            offlineVoiceAvailable = offlineVoice,
            onlineVoiceAvailable = matching.any { it.isNetworkConnectionRequired },
            voiceName = preferred?.name,
            note = note
        )
    }

    fun voiceOptions(language: AssistantLanguage, tts: TextToSpeech?): List<TtsVoiceOption> {
        val voices = tts?.let { runCatching { it.voices?.toList().orEmpty() }.getOrElse { emptyList() } }
            ?: return emptyList()
        return voices
            .filter { voice ->
                val lang = voice.locale?.language.orEmpty()
                when (language) {
                    AssistantLanguage.BENGALI -> lang.equals("bn", ignoreCase = true)
                    AssistantLanguage.HINDI -> lang.equals("hi", ignoreCase = true)
                    AssistantLanguage.ENGLISH -> lang.equals("en", ignoreCase = true)
                }
            }
            .map { voice ->
                TtsVoiceOption(
                    name = voice.name,
                    localeTag = voice.locale?.toLanguageTag().orEmpty(),
                    networkRequired = voice.isNetworkConnectionRequired
                )
            }
            .sortedWith(compareBy<TtsVoiceOption> { it.networkRequired }.thenBy { it.name })
    }

    private fun safeAvailability(tts: TextToSpeech, locale: Locale): Int =
        runCatching { tts.isLanguageAvailable(locale) }.getOrElse { TextToSpeech.LANG_NOT_SUPPORTED }

    private fun candidateLocales(language: AssistantLanguage): List<Locale> = when (language) {
        AssistantLanguage.BENGALI -> listOf(Locale("bn", "BD"), Locale("bn", "IN"), Locale("bn"))
        AssistantLanguage.HINDI -> listOf(Locale("hi", "IN"), Locale("hi"))
        AssistantLanguage.ENGLISH -> listOf(Locale("en", "US"), Locale("en"))
    }

    /** Opens the platform voice-data installer when available, otherwise TTS settings. */
    fun openVoiceInstallation() {
        val install = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (install.resolveActivity(context.packageManager) != null) {
                context.startActivity(install)
                return
            }
        } catch (_: ActivityNotFoundException) {
            // Fall through to the settings screen below.
        }
        openTtsSettings()
    }

    fun openTtsSettings() {
        // The public Settings TTS constant is unavailable on compileSdk 35, so use the platform
        // action string directly and apply flags to the Intent object.
        val settings = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (settings.resolveActivity(context.packageManager) != null) {
                context.startActivity(settings)
                return
            }
        } catch (_: ActivityNotFoundException) {
            // Fall through to general Settings below.
        }

        val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (fallback.resolveActivity(context.packageManager) != null) {
                context.startActivity(fallback)
            }
        } catch (_: ActivityNotFoundException) {
            // No launchable settings activity; leave the user on the current screen.
        }
    }
}
