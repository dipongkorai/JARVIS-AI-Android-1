package com.jarvisai.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.data.preferences.AssistantLanguage
import com.jarvisai.assistant.data.preferences.JarvisSettings
import com.jarvisai.assistant.data.repository.ProductivityRepository
import com.jarvisai.assistant.database.JarvisDatabase
import com.jarvisai.assistant.domain.ProfessionalVoice
import com.jarvisai.assistant.network.ElevenLabsClient
import com.jarvisai.assistant.security.SecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

class VoiceRecognizerManager(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        language: AssistantLanguage,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isAvailable()) {
            onError("No speech recognition service is installed on this device.")
            return
        }

        stopListening()
        _partialTranscript.value = ""

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                // Normalize dB (-2..12) to 0..1 range for the holographic waveform.
                _rmsLevel.value = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _isListening.value = false
                _rmsLevel.value = 0f
            }

            override fun onError(error: Int) {
                _isListening.value = false
                _rmsLevel.value = 0f
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try speaking again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                    else -> "Speech recognition error ($error)."
                }
                onError(message)
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                _rmsLevel.value = 0f
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    _partialTranscript.value = text
                    onFinalResult(text)
                } else {
                    onError("No speech recognized.")
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) {
                    _partialTranscript.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        // bn-BD is sent as-is; the recognizer falls back to its own supported Bengali locale.
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.code)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.code)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        recognizer.startListening(intent)
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _isListening.value = false
        _rmsLevel.value = 0f
    }
}

/**
 * Hybrid Bengali-capable voice output:
 *  1. Android TextToSpeech (offline when a real on-device voice is installed)
 *  2. Optional online TTS endpoint when the selected engine or a fallback needs it
 *  3. ElevenLabs as an explicitly selected premium provider
 * All failures degrade to the next available route instead of failing silently.
 */
class VoiceOutputEngine(
    private val context: Context,
    private val elevenLabsClient: ElevenLabsClient,
    private val settingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val productivityRepository: ProductivityRepository,
    private val onlineTtsClient: OnlineTtsClient,
    private val ttsInspector: TtsVoiceInspector
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var androidTts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null
    private var lastSettings = JarvisSettings()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastEngineNote = MutableStateFlow("Checking installed voice engines…")
    val lastEngineNote: StateFlow<String> = _lastEngineNote.asStateFlow()

    private val _voiceStatus = MutableStateFlow(VoiceStatusSnapshot())
    val voiceStatus: StateFlow<VoiceStatusSnapshot> = _voiceStatus.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    init {
        androidTts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                androidTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { _isSpeaking.value = true }
                    override fun onDone(utteranceId: String?) { _isSpeaking.value = false }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { _isSpeaking.value = false }
                })
            } else {
                _lastEngineNote.value = "Android TextToSpeech could not be initialized."
            }
            scope.launch { refreshVoiceStatus() }
        }
        scope.launch {
            settingsStore.settingsFlow.collect { settings ->
                lastSettings = settings
                refreshVoiceStatus()
            }
        }
    }

    /** Re-measures installed voices; call after Settings changes or when returning to the app. */
    fun refreshVoiceStatus() {
        scope.launch { updateStatus(lastSettings) }
    }

    private suspend fun updateStatus(settings: JarvisSettings) {
        val tts = androidTts?.takeIf { ttsReady }
        val capability = ttsInspector.inspect(settings.language, tts)
        val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
        val bengali = ttsInspector.inspect(AssistantLanguage.BENGALI, tts)
        val keyPresent = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty().isNotBlank()
        val route = VoiceRouting.choose(
            preference = settings.voiceEngine,
            languageCode = settings.language.code,
            capability = capability,
            hasElevenLabsKey = keyPresent,
            networkAvailable = ttsInspector.isNetworkAvailable(),
            elevenLabsEnabled = settings.elevenLabsEnabled,
            englishCapability = english
        )
        val voices = ttsInspector.voiceOptions(settings.language, tts)
        _availableVoices.value = voices
        _voiceStatus.value = VoiceStatusSnapshot(
            preference = settings.voiceEngine,
            delivery = route.delivery,
            languageCode = settings.language.code,
            engineLabel = capability.engineLabel,
            voiceName = capability.voiceName ?: settings.systemVoiceName,
            note = "${route.reason}. ${capability.note}",
            bengaliVoiceInstalled = bengali.languageAvailable,
            bengaliOfflineVoiceInstalled = bengali.offlineVoiceAvailable,
            availableVoices = voices.map { "${it.name} (${it.localeTag})${if (it.offline) " · offline" else " · network"}" },
            networkAvailable = ttsInspector.isNetworkAvailable(),
            lastUpdatedMillis = System.currentTimeMillis()
        )
        _lastEngineNote.value = "${route.delivery.label} · ${route.reason}"
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return

        stop()

        scope.launch {
            val settings = settingsStore.settingsFlow.first()
            lastSettings = settings
            updateStatus(settings)

            val tts = androidTts?.takeIf { ttsReady }
            val capability = ttsInspector.inspect(settings.language, tts)
            val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
            val key = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty()
            val route = VoiceRouting.choose(
                preference = settings.voiceEngine,
                languageCode = settings.language.code,
                capability = capability,
                hasElevenLabsKey = key.isNotBlank(),
                networkAvailable = ttsInspector.isNetworkAvailable(),
                elevenLabsEnabled = settings.elevenLabsEnabled,
                englishCapability = english
            )
            _lastEngineNote.value = "${route.delivery.label} · ${route.reason}"

            when {
                route.delivery == VoiceDelivery.PREMIUM -> playPremium(clean, settings, key)
                settings.voiceEngine == VoiceEnginePreference.ONLINE_TTS && route.delivery == VoiceDelivery.ONLINE ->
                    playOnline(clean, settings, null)
                route.delivery == VoiceDelivery.NONE -> {
                    _isSpeaking.value = false
                    _lastEngineNote.value = route.reason
                }
                else -> speakWithAndroidTts(clean, route.useLanguageCode, settings, capability)
            }
        }
    }

    private suspend fun playPremium(text: String, settings: JarvisSettings, key: String) {
        val profile = productivityRepository.getVoiceProfile(settings.activeVoiceProfileId)
            ?: JarvisDatabase.defaultVoiceProfiles().first()
        _isSpeaking.value = true
        elevenLabsClient.synthesizeToFile(key, profile, text).fold(
            onSuccess = { file ->
                _lastEngineNote.value = "Premium online · ElevenLabs (${profile.name})"
                playMp3File(file)
            },
            onFailure = { err ->
                _lastEngineNote.value = "ElevenLabs failed (${err.message?.take(40)}); switching to local voice"
                fallbackAfterFailure(text, settings, err.message.orEmpty())
            }
        )
    }

    private suspend fun playOnline(
        text: String,
        settings: JarvisSettings,
        failureReason: String?,
        allowOnlineRetry: Boolean = true
    ) {
        _isSpeaking.value = true
        val endpoint = settings.onlineTtsEndpoint.ifBlank { VoiceRouting.DEFAULT_ONLINE_ENDPOINT }
        onlineTtsClient.synthesizeToFile(text, settings.language.code, endpoint).fold(
            onSuccess = { file ->
                _lastEngineNote.value = "Online · cloud TTS (${settings.language.code})"
                playMp3File(file)
            },
            onFailure = { err ->
                _isSpeaking.value = false
                val message = listOfNotNull(failureReason, err.message).joinToString("; ").take(80)
                fallbackAfterFailure(text, settings, message, allowOnlineRetry = false)
            }
        )
    }

    private suspend fun fallbackAfterFailure(
        text: String,
        settings: JarvisSettings,
        reason: String,
        allowOnlineRetry: Boolean = true
    ) {
        val tts = androidTts?.takeIf { ttsReady }
        val capability = ttsInspector.inspect(settings.language, tts)
        if (capability.languageAvailable) {
            _lastEngineNote.value = "Fallback · Android TTS (${reason.take(40)})"
            speakWithAndroidTts(text, settings.language.code, settings, capability)
            return
        }
        if (allowOnlineRetry && ttsInspector.isNetworkAvailable()) {
            playOnline(text, settings, reason, allowOnlineRetry = false)
            return
        }
        val english = ttsInspector.inspect(AssistantLanguage.ENGLISH, tts)
        if (english.languageAvailable) {
            _lastEngineNote.value = "Fallback · English TTS (requested voice unavailable)"
            speakWithAndroidTts(text, "en-US", settings, english)
        } else {
            _isSpeaking.value = false
            _lastEngineNote.value = "No voice engine available: $reason"
        }
    }

    fun previewElevenLabsProfile(
        voiceId: String,
        sampleText: String = "Systems online. I am JARVIS, ready to assist you."
    ) {
        scope.launch {
            val key = secretStore.readSecret(SecretStore.SLOT_ELEVENLABS).orEmpty()
            if (key.isBlank()) {
                _lastEngineNote.value = "Add an ElevenLabs API key to preview neural voices"
                speakWithAndroidTts(sampleText, "en-US", lastSettings, ttsInspector.inspect(AssistantLanguage.ENGLISH, androidTts?.takeIf { ttsReady }))
                return@launch
            }
            val profile = productivityRepository.getVoiceProfile(voiceId)
                ?: JarvisDatabase.defaultVoiceProfiles().first()

            _isSpeaking.value = true
            elevenLabsClient.synthesizeToFile(key, profile, sampleText).fold(
                onSuccess = { file ->
                    _lastEngineNote.value = "Previewing ${profile.name}"
                    playMp3File(file)
                },
                onFailure = { err ->
                    _isSpeaking.value = false
                    _lastEngineNote.value = "Preview error: ${err.message}"
                }
            )
        }
    }

    private fun playMp3File(file: File) {
        runCatching {
            activeTempFile?.delete()
            activeTempFile = file
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    _isSpeaking.value = false
                    it.release()
                    mediaPlayer = null
                    file.delete()
                }
                setOnErrorListener { mp, _, _ ->
                    _isSpeaking.value = false
                    mp.release()
                    mediaPlayer = null
                    true
                }
                prepare()
                start()
            }
        }.onFailure {
            _isSpeaking.value = false
            _lastEngineNote.value = "Audio playback failed: ${it.message?.take(60)}"
        }
    }

    private fun speakWithAndroidTts(
        text: String,
        languageCode: String,
        settings: JarvisSettings,
        capability: TtsCapability
    ) {
        val tts = androidTts
        if (!ttsReady || tts == null) {
            _isSpeaking.value = false
            _lastEngineNote.value = "Android TTS is not installed or could not start."
            return
        }
        val locale = Locale.forLanguageTag(languageCode)
        val availability = runCatching { tts.isLanguageAvailable(locale) }.getOrElse { TextToSpeech.LANG_NOT_SUPPORTED }
        if (availability < TextToSpeech.LANG_AVAILABLE) {
            _isSpeaking.value = false
            _lastEngineNote.value = "Voice data missing for $languageCode (${capability.note.take(60)})"
            return
        }
        runCatching {
            tts.language = locale
            if (settings.systemVoiceName.isNotBlank()) {
                tts.voices?.firstOrNull { it.name == settings.systemVoiceName }?.let { tts.voice = it }
            }
            val cadence = ProfessionalVoice.cadence(
                enabled = settings.professionalBengaliVoice,
                languageCode = settings.language.code,
                baseRate = settings.speechRate,
                basePitch = settings.speechPitch
            )
            tts.setSpeechRate(cadence.rate)
            tts.setPitch(cadence.pitch)
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_${System.currentTimeMillis()}")
        }.onFailure { err ->
            _isSpeaking.value = false
            _lastEngineNote.value = "TTS error: ${err.message?.take(60)}"
        }
    }

    fun stop() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        activeTempFile?.delete()
        activeTempFile = null
        androidTts?.stop()
        _isSpeaking.value = false
    }

    fun shutdown() {
        stop()
        androidTts?.shutdown()
        androidTts = null
        ttsReady = false
    }
}
