package com.jarvisai.assistant.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvisai.assistant.domain.provider.ProviderFailureClassifier
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.domain.provider.StreamTimeoutPolicy
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.providers.ProviderRuntimeConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

sealed interface StreamChunk {
    data class Token(val text: String) : StreamChunk
    data object Completed : StreamChunk
    data class Failure(
        val message: String,
        val kind: ProviderFailureKind = ProviderFailureKind.UNKNOWN
    ) : StreamChunk

    /**
     * Emitted by the repository when a provider has been selected for this turn
     * (before tokens). Carries the actual responding provider/model so UI and
     * persistence can attribute the assistant message correctly even after
     * failover. Never fabricated: only emitted for a real selected route.
     */
    data class SourceSelected(
        val providerId: String,
        val providerName: String,
        val model: String,
        val failoverUsed: Boolean
    ) : StreamChunk
}

class LlmChatClient(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun streamChat(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: List<ChatMessageDto>,
        firstTokenTimeoutMillis: Long = StreamTimeoutPolicy.DEFAULT_FIRST_TOKEN_TIMEOUT_MS,
        idleTimeoutMillis: Long = StreamTimeoutPolicy.DEFAULT_IDLE_TIMEOUT_MS
    ): Flow<StreamChunk> = callbackFlow {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            trySend(StreamChunk.Failure(endpointError, ProviderFailureKind.CONFIGURATION))
            close()
            return@callbackFlow
        }
        val url = "${config.effectiveBaseUrl}/chat/completions"
        val payload = gson.toJson(
            ChatCompletionRequest(
                model = config.model,
                messages = messages,
                stream = true
            )
        )

        val request = buildAuthorizedRequest(url, config.provider, apiKey)
            .post(payload.toRequestBody(jsonMediaType))
            .header("Accept", "text/event-stream")
            .build()

        val factory = EventSources.createFactory(okHttpClient)
        val completed = AtomicBoolean(false)
        val gotFirstToken = AtomicBoolean(false)
        val activityDeadlineNanos = AtomicLong(
            StreamTimeoutPolicy.deadlineNanos(System.nanoTime(), firstTokenTimeoutMillis)
        )
        val idleNanos = StreamTimeoutPolicy.toNanos(idleTimeoutMillis)
        val sourceRef = AtomicReference<EventSource?>(null)

        val eventSource = factory.newEventSource(request, object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (completed.get()) return
                if (data == "[DONE]") {
                    if (completed.compareAndSet(false, true)) {
                        trySend(StreamChunk.Completed)
                        close()
                    }
                    return
                }
                val chunk = runCatching { gson.fromJson(data, ChatCompletionResponse::class.java) }.getOrNull()
                val delta = chunk?.choices?.firstOrNull()?.delta
                val tokenText = delta?.content ?: delta?.reasoningContent
                if (!tokenText.isNullOrEmpty()) {
                    if (completed.get()) return
                    gotFirstToken.set(true)
                    activityDeadlineNanos.set(System.nanoTime() + idleNanos)
                    trySend(StreamChunk.Token(tokenText))
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (completed.compareAndSet(false, true)) {
                    trySend(StreamChunk.Completed)
                }
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                if (!completed.compareAndSet(false, true)) return
                val detail = parseHttpError(response, t)
                val kind = ProviderFailureClassifier.classify(detail, response?.code)
                trySend(StreamChunk.Failure(detail, kind))
                close()
            }
        })
        sourceRef.set(eventSource)

        val watchdog = launch(Dispatchers.Default) {
            while (isActive && !completed.get()) {
                val now = System.nanoTime()
                val deadline = activityDeadlineNanos.get()
                if (StreamTimeoutPolicy.hasExpired(deadline, now)) {
                    if (completed.compareAndSet(false, true)) {
                        val message = StreamTimeoutPolicy.failureMessage(gotFirstToken.get())
                        sourceRef.get()?.cancel()
                        trySend(StreamChunk.Failure(message, StreamTimeoutPolicy.failureKind()))
                        close()
                    }
                    break
                }
                delay(StreamTimeoutPolicy.nextPollMillis(deadline, now))
            }
        }

        awaitClose {
            watchdog.cancel()
            eventSource.cancel()
        }
    }

    suspend fun completeWithRetry(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: List<ChatMessageDto>,
        maxAttempts: Int = 3
    ): Result<String> = withContext(Dispatchers.IO) {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            return@withContext Result.failure(IllegalStateException(endpointError))
        }
        var lastError: Throwable? = null
        repeat(maxAttempts) { attempt ->
            try {
                val url = "${config.effectiveBaseUrl}/chat/completions"
                val payload = gson.toJson(
                    ChatCompletionRequest(
                        model = config.model,
                        messages = messages,
                        stream = false
                    )
                )
                val request = buildAuthorizedRequest(url, config.provider, apiKey)
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(response.code, bodyString)
                        if (response.code == 408 || response.code == 429 || response.code >= 500) {
                            lastError = IOException(msg)
                        } else {
                            return@withContext Result.failure(IllegalStateException(msg))
                        }
                    } else {
                        val parsed = gson.fromJson(bodyString, ChatCompletionResponse::class.java)
                        val msgContent = parsed.choices?.firstOrNull()?.message?.content
                            ?: parsed.choices?.firstOrNull()?.message?.reasoningContent
                        if (msgContent.isNullOrBlank()) {
                            return@withContext Result.failure(IllegalStateException("Provider returned an empty response."))
                        }
                        return@withContext Result.success(msgContent)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
            if (attempt < maxAttempts - 1) {
                // Exponential backoff (750, 1500, 3000 … capped), never an infinite retry.
                delay(com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier.retryDelayMillis(attempt))
            }
        }
        Result.failure(lastError ?: IOException("Failed to contact ${config.provider.displayName}"))
    }

    suspend fun completeWithTools(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: List<ChatMessageDto>,
        tools: List<LlmToolDefinition>,
        toolChoice: String = "auto",
        maxAttempts: Int = 2
    ): Result<LlmToolCompletion> = withContext(Dispatchers.IO) {
        val messagesArr = JsonArray().apply {
            messages.forEach { m ->
                add(JsonObject().apply {
                    addProperty("role", m.role)
                    addProperty("content", m.content)
                })
            }
        }
        completeWithToolsRaw(config, apiKey, messagesArr, tools, toolChoice, maxAttempts)
    }

    suspend fun completeWithToolsRaw(
        config: ProviderRuntimeConfig,
        apiKey: String,
        messages: JsonArray,
        tools: List<LlmToolDefinition>,
        toolChoice: String = "auto",
        maxAttempts: Int = 2
    ): Result<LlmToolCompletion> = withContext(Dispatchers.IO) {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            return@withContext Result.failure(IllegalStateException(endpointError))
        }
        if (tools.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No tools provided"))
        var lastError: Throwable? = null
        repeat(maxAttempts) { attempt ->
            try {
                val url = "${config.effectiveBaseUrl}/chat/completions"
                val toolsArr = JsonArray().apply { tools.forEach { add(it.toJson()) } }
                val payload = JsonObject().apply {
                    addProperty("model", config.model)
                    add("messages", messages)
                    add("tools", toolsArr)
                    addProperty("tool_choice", toolChoice)
                    addProperty("stream", false)
                }
                val request = buildAuthorizedRequest(url, config.provider, apiKey)
                    .post(gson.toJson(payload).toRequestBody(jsonMediaType))
                    .build()
                okHttpClient.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(response.code, bodyString)
                        // Unsupported tool calling / bad request should not be retried as transient.
                        if (response.code == 408 || response.code == 429 || response.code >= 500) {
                            lastError = IOException(msg)
                        } else {
                            return@withContext Result.failure(IllegalStateException(msg))
                        }
                    } else {
                        val root = runCatching { gson.fromJson(bodyString, JsonObject::class.java) }.getOrNull()
                            ?: return@withContext Result.failure(IllegalStateException("Invalid tool-calling response."))
                        val choice = root.getAsJsonArray("choices")?.firstOrNull()?.asJsonObject
                        val message = choice?.getAsJsonObject("message")
                        val content = when {
                            message?.get("content") == null || message.get("content").isJsonNull -> null
                            message.get("content").isJsonPrimitive -> message.get("content").asString
                            else -> message.get("content").toString()
                        }
                        val toolCalls = mutableListOf<LlmToolCall>()
                        val arr = message?.getAsJsonArray("tool_calls")
                        if (arr != null) {
                            for (el in arr) {
                                val obj = el.asJsonObject
                                val fn = obj.getAsJsonObject("function") ?: continue
                                val name = fn.get("name")?.asString?.trim().orEmpty()
                                if (name.isBlank()) continue
                                val id = obj.get("id")?.asString?.takeIf { it.isNotBlank() } ?: "toolcall_${toolCalls.size + 1}"
                                val args = when {
                                    fn.get("arguments") == null || fn.get("arguments").isJsonNull -> "{}"
                                    fn.get("arguments").isJsonPrimitive -> fn.get("arguments").asString
                                    else -> fn.get("arguments").toString()
                                }
                                toolCalls += LlmToolCall(id = id, name = name, argumentsJson = args)
                            }
                        }
                        val finish = choice?.get("finish_reason")?.takeUnless { it.isJsonNull }?.asString
                        return@withContext Result.success(LlmToolCompletion(content = content, toolCalls = toolCalls, rawFinishReason = finish))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
            } catch (e: Exception) {
                return@withContext Result.failure(e)
            }
            if (attempt < maxAttempts - 1) {
                delay(com.jarvisai.assistant.domain.termux.TermuxConnectionClassifier.retryDelayMillis(attempt))
            }
        }
        Result.failure(lastError ?: IOException("Failed to contact ${config.provider.displayName}"))
    }

    suspend fun analyzeImageWithVisionModel(
        config: ProviderRuntimeConfig,
        apiKey: String,
        prompt: String,
        imageBase64Jpeg: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
        if (endpointError != null) {
            return@withContext Result.failure(IllegalStateException(endpointError))
        }
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Vision prompt cannot be blank."))
        }
        if (imageBase64Jpeg.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Image data cannot be empty."))
        }

        val url = "${config.effectiveBaseUrl}/chat/completions"
        val textPart = JsonObject().apply {
            addProperty("type", "text")
            addProperty("text", cleanPrompt)
        }
        val imageUrlObj = JsonObject().apply {
            addProperty("url", "data:image/jpeg;base64,$imageBase64Jpeg")
        }
        val imagePart = JsonObject().apply {
            addProperty("type", "image_url")
            add("image_url", imageUrlObj)
        }
        val contentArr = JsonArray().apply {
            add(textPart)
            add(imagePart)
        }
        val userMsg = JsonObject().apply {
            addProperty("role", "user")
            add("content", contentArr)
        }
        val messagesArr = JsonArray().apply { add(userMsg) }
        val payload = JsonObject().apply {
            addProperty("model", config.model)
            add("messages", messagesArr)
            addProperty("stream", false)
        }

        val request = buildAuthorizedRequest(url, config.provider, apiKey)
            .post(gson.toJson(payload).toRequestBody(jsonMediaType))
            .build()

        val call = okHttpClient.newCall(request)
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            try {
                call.execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(response.code, bodyString)
                        if (cont.isActive) cont.resume(Result.failure(IllegalStateException(msg)))
                        return@suspendCancellableCoroutine
                    }
                    val parsed = gson.fromJson(bodyString, ChatCompletionResponse::class.java)
                    val msgContent = parsed.choices?.firstOrNull()?.message?.content
                        ?: parsed.choices?.firstOrNull()?.message?.reasoningContent
                    if (msgContent.isNullOrBlank()) {
                        if (cont.isActive) {
                            cont.resume(Result.failure(IllegalStateException("Provider returned an empty vision response.")))
                        }
                    } else {
                        if (cont.isActive) cont.resume(Result.success(msgContent))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(Result.failure(e))
            }
        }
    }

    suspend fun fetchAvailableModels(
        config: ProviderRuntimeConfig,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        try {
            val endpointError = EndpointSecurity.validateEndpoint(config.effectiveBaseUrl)
            if (endpointError != null) error(endpointError)
            val url = "${config.effectiveBaseUrl}/models"
            val request = buildAuthorizedRequest(url, config.provider, apiKey).get().build()
            okHttpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException(extractErrorMessage(response.code, body))
                }
                val list = gson.fromJson(body, ModelsListResponse::class.java)
                Result.success(list.data?.map { it.id }?.sorted().orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun buildAuthorizedRequest(
        url: String,
        provider: AiProviderType,
        apiKey: String
    ): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }

        if (provider == AiProviderType.OPENROUTER) {
            builder.header("HTTP-Referer", "https://github.com/jarvis-ai-android")
            builder.header("X-Title", "JARVIS AI Android")
        }
        return builder
    }

    private fun parseHttpError(response: Response?, t: Throwable?): String {
        val code = response?.code
        val body = runCatching { response?.body?.string() }.getOrNull().orEmpty()
        return if (code != null) {
            extractErrorMessage(code, body)
        } else {
            t?.message ?: "Streaming connection interrupted"
        }
    }

    private fun extractErrorMessage(code: Int, body: String): String {
        val parsed = runCatching { gson.fromJson(body, ApiErrorResponse::class.java) }.getOrNull()
        val detail = parsed?.error?.message ?: parsed?.message ?: body.take(240)
        return when (code) {
            401 -> "Authentication failed (HTTP 401): Check your API key. $detail"
            429 -> "Rate limit exceeded (HTTP 429): Slow down or switch providers. $detail"
            else -> "HTTP $code: $detail"
        }.trim()
    }
}
