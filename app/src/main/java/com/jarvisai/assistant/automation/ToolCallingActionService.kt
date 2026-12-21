package com.jarvisai.assistant.automation

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvisai.assistant.data.preferences.AppSettingsStore
import com.jarvisai.assistant.network.ChatMessageDto
import com.jarvisai.assistant.network.LlmChatClient
import com.jarvisai.assistant.network.StreamChunk
import com.jarvisai.assistant.providers.AiProviderType
import com.jarvisai.assistant.security.SecretStore
import kotlinx.coroutines.flow.first

class ToolCallingActionService(
    private val llmChatClient: LlmChatClient,
    private val appSettingsStore: AppSettingsStore,
    private val secretStore: SecretStore,
    private val automationManager: PhoneAutomationManager,
    private val gson: Gson
) {
    data class ToolActionResult(
        val handled: Boolean,
        val reply: String = "",
        val sourceProviderName: String? = null,
        val sourceModel: String? = null,
        val toolExecuted: Boolean = false
    )

    suspend fun tryHandle(
        userText: String,
        systemPrompt: String,
        recentHistory: List<Pair<String, String>> = emptyList()
    ): ToolActionResult {
        val settings = appSettingsStore.settingsFlow.first()
        val provider = settings.activeProvider
        val model = appSettingsStore.providerModelFlow(provider).first()
        val endpoint = appSettingsStore.providerEndpointFlow(provider).first()
        val apiKey = secretStore.readSecret(SecretStore.providerSlot(provider.id)).orEmpty()
        if (model.isBlank()) return ToolActionResult(false)
        if (apiKey.isBlank() && provider != AiProviderType.TERMUX_LOCAL) return ToolActionResult(false)
        val config = com.jarvisai.assistant.providers.ProviderRuntimeConfig(
            provider = provider,
            model = model,
            customEndpoint = endpoint,
            hasApiKey = apiKey.isNotBlank()
        )

        val messages = JsonArray().apply {
            add(JsonObject().apply { addProperty("role", "system"); addProperty("content", systemPrompt) })
            // Bounded conversation context (preserve order). Exclude current user text if already present.
            val trimmed = recentHistory.takeLast(8)
            trimmed.forEach { (role, content) ->
                if (role != "user" && role != "assistant") return@forEach
                val c = content.trim()
                if (c.isBlank()) return@forEach
                add(JsonObject().apply { addProperty("role", role); addProperty("content", c.take(1200)) })
            }
            val last = trimmed.lastOrNull()
            if (!(last?.first == "user" && last.second.trim() == userText.trim())) {
                add(JsonObject().apply { addProperty("role", "user"); addProperty("content", userText) })
            }
        }
        val tools = AssistantToolRouter.definitions()
        var rounds = 0
        var toolExecuted = false
        while (rounds < 3) {
            rounds++
            val completion = llmChatClient.completeWithToolsRaw(config, apiKey, messages, tools, toolChoice = "auto")
                .getOrElse { err ->
                    // unsupported tool calling / config / transient -> fallback to normal chat
                    return ToolActionResult(false)
                }
            val calls = completion.toolCalls
            if (calls.isEmpty()) {
                val text = completion.content?.trim().orEmpty()
                return if (toolExecuted && text.isNotBlank()) {
                    ToolActionResult(true, text, provider.displayName, model, toolExecuted = true)
                } else {
                    ToolActionResult(false) // let normal chat answer
                }
            }

            // append assistant message with tool_calls
            val assistantMsg = JsonObject().apply {
                addProperty("role", "assistant")
                if (completion.content != null) addProperty("content", completion.content) else add("content", null)
                add("tool_calls", JsonArray().apply {
                    calls.forEach { c ->
                        add(JsonObject().apply {
                            addProperty("id", c.id)
                            addProperty("type", "function")
                            add("function", JsonObject().apply {
                                addProperty("name", c.name)
                                addProperty("arguments", c.argumentsJson)
                            })
                        })
                    }
                })
            }
            messages.add(assistantMsg)

            for (call in calls) {
                val result = executeToolCall(call.name, call.argumentsJson)
                toolExecuted = toolExecuted || result.toolExecuted
                messages.add(JsonObject().apply {
                    addProperty("role", "tool")
                    addProperty("tool_call_id", call.id)
                    addProperty("name", call.name)
                    addProperty("content", result.content)
                })
                // If answer_user was used and no actual device tool executed, return it directly.
                if (call.name == "answer_user" && !toolExecuted) {
                    return ToolActionResult(true, result.content, provider.displayName, model, toolExecuted = false)
                }
            }
        }
        return ToolActionResult(true, if (toolExecuted) "Action completed with tool calls." else "I couldn't complete that safely.", provider.displayName, model, toolExecuted)
    }

    private data class ToolResult(val content: String, val toolExecuted: Boolean = false)

    private fun executeToolCall(name: String, argumentsJson: String): ToolResult {
        if (name == "answer_user") {
            val args = AssistantToolRouter.parseArgs(argumentsJson)
            val text = args?.get("text")?.asString?.trim().orEmpty().ifBlank { "I need more details to help safely." }
            return ToolResult(text, toolExecuted = false)
        }
        val intent = AssistantToolRouter.intentForTool(name, argumentsJson).getOrElse {
            return ToolResult("Tool arguments invalid: ${it.message ?: "validation failed"}", toolExecuted = false)
        }
        if (intent is com.jarvisai.assistant.domain.AssistantIntent.None) {
            return ToolResult("No safe action mapped for tool.", toolExecuted = false)
        }
        val outcome = automationManager.execute(intent)
        return ToolResult(
            gson.toJson(JsonObject().apply {
                addProperty("ok", outcome.success)
                addProperty("message", outcome.message)
                addProperty("requiresConfirmation", outcome.pendingConfirmation != null)
                addProperty("hasDisambiguation", outcome.disambiguation != null)
            }),
            toolExecuted = true
        )
    }
}
