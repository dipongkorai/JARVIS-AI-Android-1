package com.jarvisai.assistant.presentation

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.domain.activity.ActionLedger
import com.jarvisai.assistant.domain.activity.ActionLedgerPolicy
import com.jarvisai.assistant.domain.activity.LedgerOutcome
import com.jarvisai.assistant.domain.vision.CloudVisionGateResult
import com.jarvisai.assistant.domain.vision.VisionImagePolicy
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.NetworkAvailability
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import com.jarvisai.assistant.security.SecretStore
import com.jarvisai.assistant.utils.VisionImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CloudVisionUiState(
    val activeProviderName: String = "",
    val activeModel: String = "",
    val consentGranted: Boolean = false,
    val consentPromptVisible: Boolean = false,
    val pendingPrompt: String = "Describe what is visible in this image and read any clear text.",
    val isAnalyzing: Boolean = false,
    val resultText: String? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

/**
 * Handles explicit cloud-processing consent, cancellable cloud vision requests,
 * provider error reporting, and privacy-safe ActionLedger auditing (S15.5).
 */
class VisionViewModel(
    private val settingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val llmChatClient: LlmChatClient,
    private val networkAvailability: NetworkAvailability,
    private val actionLedger: ActionLedger
) : ViewModel() {

    private val _cloudState = MutableStateFlow(CloudVisionUiState())
    val cloudState: StateFlow<CloudVisionUiState> = _cloudState.asStateFlow()

    private var activeJob: Job? = null

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { settings ->
                val model = settingsStore.providerModelFlow(settings.activeProvider).first()
                _cloudState.value = _cloudState.value.copy(
                    activeProviderName = settings.activeProvider.displayName,
                    activeModel = model.ifBlank { settings.activeProvider.defaultModel },
                    consentGranted = settings.cloudVisionConsentGranted
                )
            }
        }
    }

    fun recordLocalVisionEvent(action: String, success: Boolean) {
        ActionLedgerPolicy.eventForVision(
            action = action,
            outcome = if (success) LedgerOutcome.SUCCEEDED else LedgerOutcome.FAILED
        )?.let { event -> runCatching { actionLedger.record(event) } }
    }

    fun requestCloudAnalysis(
        bitmap: Bitmap?,
        prompt: String = "Describe what is clearly visible in this image and read any legible text."
    ) {
        if (bitmap == null) {
            _cloudState.value = _cloudState.value.copy(errorMessage = "Capture or select a valid image first.")
            return
        }
        viewModelScope.launch {
            val settings = settingsStore.settingsFlow.first()
            val provider = settings.activeProvider
            val key = secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
            val gate = VisionImagePolicy.evaluateCloudGate(
                explicitConsentGranted = settings.cloudVisionConsentGranted,
                hasApiKey = key.isNotBlank(),
                isLocalProvider = provider == AiProviderType.TERMUX_LOCAL,
                networkAvailable = networkAvailability.hasValidatedInternet()
            )
            when (gate) {
                CloudVisionGateResult.ConsentRequired -> {
                    ActionLedgerPolicy.eventForVision("cloud_vision_request", LedgerOutcome.AWAITING_CONFIRMATION)
                        ?.let { runCatching { actionLedger.record(it) } }
                    _cloudState.value = _cloudState.value.copy(
                        consentPromptVisible = true,
                        pendingPrompt = prompt,
                        errorMessage = null,
                        statusMessage = "Explicit consent required before sending image to ${provider.displayName}."
                    )
                }
                CloudVisionGateResult.MissingCredentials -> {
                    _cloudState.value = _cloudState.value.copy(
                        errorMessage = "No API key configured for ${provider.displayName}. Add one in API Key Management.",
                        statusMessage = "Missing provider credentials."
                    )
                }
                CloudVisionGateResult.Offline -> {
                    _cloudState.value = _cloudState.value.copy(
                        errorMessage = "No internet connection. Cloud vision analysis requires network access.",
                        statusMessage = "Offline — cloud analysis unavailable."
                    )
                }
                CloudVisionGateResult.Allowed -> {
                    executeCloudAnalysis(bitmap, prompt)
                }
            }
        }
    }

    fun confirmCloudConsentAndAnalyze(rememberConsent: Boolean, bitmap: Bitmap?) {
        val prompt = _cloudState.value.pendingPrompt
        viewModelScope.launch {
            if (rememberConsent) {
                settingsStore.setCloudVisionConsentGranted(true)
            }
            ActionLedgerPolicy.eventForVision("confirmed_cloud_vision", LedgerOutcome.CONFIRMED)
                ?.let { runCatching { actionLedger.record(it) } }
            _cloudState.value = _cloudState.value.copy(consentPromptVisible = false)
            if (bitmap != null) {
                executeCloudAnalysis(bitmap, prompt, consentedForTurn = true)
            }
        }
    }

    fun dismissCloudConsent() {
        ActionLedgerPolicy.eventForVision("cancelled_cloud_vision", LedgerOutcome.CANCELLED)
            ?.let { runCatching { actionLedger.record(it) } }
        _cloudState.value = _cloudState.value.copy(
            consentPromptVisible = false,
            statusMessage = "Cloud vision upload cancelled. Image stayed on device."
        )
    }

    fun revokeCloudConsent() {
        viewModelScope.launch {
            settingsStore.setCloudVisionConsentGranted(false)
            _cloudState.value = _cloudState.value.copy(
                consentGranted = false,
                statusMessage = "Cloud vision consent revoked."
            )
        }
    }

    fun cancelCloudAnalysis() {
        activeJob?.cancel(CancellationException("Cloud vision analysis cancelled by user."))
        activeJob = null
        _cloudState.value = _cloudState.value.copy(
            isAnalyzing = false,
            errorMessage = null,
            statusMessage = "Cloud vision analysis cancelled."
        )
    }

    fun clearResults() {
        cancelCloudAnalysis()
        _cloudState.value = _cloudState.value.copy(
            resultText = null,
            errorMessage = null,
            statusMessage = null
        )
    }

    private fun executeCloudAnalysis(
        bitmap: Bitmap,
        prompt: String,
        consentedForTurn: Boolean = false
    ) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val settings = settingsStore.settingsFlow.first()
            val provider = settings.activeProvider
            val key = secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
            val gate = VisionImagePolicy.evaluateCloudGate(
                explicitConsentGranted = consentedForTurn || settings.cloudVisionConsentGranted,
                hasApiKey = key.isNotBlank(),
                isLocalProvider = provider == AiProviderType.TERMUX_LOCAL,
                networkAvailable = networkAvailability.hasValidatedInternet()
            )
            when (gate) {
                CloudVisionGateResult.ConsentRequired -> {
                    _cloudState.value = _cloudState.value.copy(consentPromptVisible = true)
                    return@launch
                }
                CloudVisionGateResult.MissingCredentials -> {
                    _cloudState.value = _cloudState.value.copy(
                        errorMessage = "No API key configured for ${provider.displayName}.",
                        isAnalyzing = false
                    )
                    return@launch
                }
                CloudVisionGateResult.Offline -> {
                    _cloudState.value = _cloudState.value.copy(
                        errorMessage = "No internet connection. Cloud vision analysis failed.",
                        isAnalyzing = false
                    )
                    return@launch
                }
                CloudVisionGateResult.Allowed -> Unit
            }

            val model = settingsStore.providerModelFlow(provider).first()
            val endpoint = settingsStore.providerEndpointFlow(provider).first()
            val config = ProviderRuntimeConfig(provider, model, endpoint, key.isNotBlank())

            _cloudState.value = _cloudState.value.copy(
                isAnalyzing = true,
                errorMessage = null,
                resultText = null,
                statusMessage = "Analyzing image with ${provider.displayName}..."
            )
            try {
                val base64 = withContext(Dispatchers.Default) {
                    VisionImageLoader.encodeJpegBase64(bitmap)
                }
                val result = llmChatClient.analyzeImageWithVisionModel(
                    config = config,
                    apiKey = key,
                    prompt = prompt,
                    imageBase64Jpeg = base64
                )
                result.fold(
                    onSuccess = { reply ->
                        _cloudState.value = _cloudState.value.copy(
                            isAnalyzing = false,
                            resultText = reply,
                            errorMessage = null,
                            statusMessage = "Cloud vision analysis complete (${provider.displayName})."
                        )
                    },
                    onFailure = { err ->
                        ActionLedgerPolicy.eventForVision("confirmed_cloud_vision", LedgerOutcome.FAILED)
                            ?.let { runCatching { actionLedger.record(it) } }
                        _cloudState.value = _cloudState.value.copy(
                            isAnalyzing = false,
                            errorMessage = "Cloud vision failed: ${err.message ?: "provider error"}",
                            statusMessage = "Cloud vision failed."
                        )
                    }
                )
            } catch (e: CancellationException) {
                _cloudState.value = _cloudState.value.copy(
                    isAnalyzing = false,
                    statusMessage = "Cloud vision analysis cancelled."
                )
                throw e
            } finally {
                activeJob = null
            }
        }
    }

    override fun onCleared() {
        activeJob?.cancel()
        super.onCleared()
    }
}
