package com.jarvisai.assistant.network

import com.google.gson.annotations.SerializedName

data class ChatMessageDto(
    val role: String,
    val content: String
)

data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val stream: Boolean = false,
    val temperature: Double = 0.7
)

data class ChatCompletionResponse(
    val id: String? = null,
    val choices: List<ChatChoiceDto>? = null,
    val error: ApiErrorBody? = null
)

data class ChatChoiceDto(
    val index: Int = 0,
    val message: ChatMessageContentDto? = null,
    val delta: ChatMessageContentDto? = null,
    @SerializedName("finish_reason") val finishReason: String? = null
)

data class ChatMessageContentDto(
    val role: String? = null,
    val content: String? = null,
    @SerializedName("reasoning_content") val reasoningContent: String? = null
)

data class ApiErrorResponse(
    val error: ApiErrorBody? = null,
    val message: String? = null
)

data class ApiErrorBody(
    val message: String? = null,
    val type: String? = null,
    val code: String? = null
)

data class ModelsListResponse(
    val data: List<RemoteModelDto>? = null
)

data class RemoteModelDto(
    val id: String
)

// ElevenLabs DTOs
data class ElevenLabsTtsRequest(
    val text: String,
    @SerializedName("model_id") val modelId: String = "eleven_multilingual_v2",
    @SerializedName("voice_settings") val voiceSettings: ElevenLabsVoiceSettings
)

data class ElevenLabsVoiceSettings(
    val stability: Float,
    @SerializedName("similarity_boost") val similarityBoost: Float,
    val style: Float = 0.25f,
    @SerializedName("use_speaker_boost") val useSpeakerBoost: Boolean = true
)

data class ElevenLabsVoicesResponse(
    val voices: List<ElevenLabsRemoteVoice>? = null
)

data class ElevenLabsRemoteVoice(
    @SerializedName("voice_id") val voiceId: String,
    val name: String,
    val category: String? = null,
    val description: String? = null
)
