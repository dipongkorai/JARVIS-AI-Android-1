package com.jarvisai.assistant.network

import com.google.gson.JsonArray
import com.google.gson.JsonObject

data class LlmToolDefinition(
    val name: String,
    val description: String,
    val properties: JsonObject,
    val required: List<String> = emptyList()
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("type", "function")
        add("function", JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            add("parameters", JsonObject().apply {
                addProperty("type", "object")
                add("properties", properties)
                add("required", JsonArray().apply { required.forEach { add(it) } })
            })
        })
    }
}

data class LlmToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

data class LlmToolCompletion(
    val content: String? = null,
    val toolCalls: List<LlmToolCall> = emptyList(),
    val rawFinishReason: String? = null
)
