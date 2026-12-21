package com.jarvisai.assistant.automation

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.IntentParser
import com.jarvisai.assistant.network.LlmToolDefinition

/**
 * Safe, schema-defined Android tools for LLM tool-calling. Tools map to existing
 * validated AssistantIntent/PhoneAutomationManager paths. No arbitrary shell/file/URL execution.
 */
object AssistantToolRouter {

    fun definitions(): List<LlmToolDefinition> = listOf(
        LlmToolDefinition(
            name = "control_flashlight",
            description = "Turn the device flashlight on or off.",
            properties = JsonObject().apply {
                add("enabled", JsonObject().apply { addProperty("type", "boolean"); addProperty("description", "true to turn on, false to turn off") })
            },
            required = listOf("enabled")
        ),
        LlmToolDefinition(
            name = "launch_app",
            description = "Open an installed app by name. Use only when user asked to open/launch an app.",
            properties = JsonObject().apply {
                add("app_name", JsonObject().apply { addProperty("type", "string"); addProperty("description", "App name, e.g. YouTube, Facebook, Settings") })
            },
            required = listOf("app_name")
        ),
        LlmToolDefinition(
            name = "open_android_settings",
            description = "Open an Android settings screen.",
            properties = JsonObject().apply {
                add("target", JsonObject().apply { addProperty("type", "string"); addProperty("enum", com.google.gson.JsonArray().apply { listOf("main","wifi","bluetooth").forEach { add(it) } }); addProperty("description", "Settings target") })
            },
            required = listOf("target")
        ),
        LlmToolDefinition(
            name = "adjust_volume",
            description = "Adjust media volume.",
            properties = JsonObject().apply {
                add("action", JsonObject().apply { addProperty("type", "string"); addProperty("enum", com.google.gson.JsonArray().apply { listOf("up","down","mute").forEach { add(it) } }) })
            },
            required = listOf("action")
        ),
        LlmToolDefinition(
            name = "adjust_brightness",
            description = "Adjust screen brightness.",
            properties = JsonObject().apply {
                add("action", JsonObject().apply { addProperty("type", "string"); addProperty("enum", com.google.gson.JsonArray().apply { listOf("up","down").forEach { add(it) } }) })
            },
            required = listOf("action")
        ),
        LlmToolDefinition(
            name = "screen_action",
            description = "Interact with the currently visible screen via accessibility. Only for explicit user-requested UI actions.",
            properties = JsonObject().apply {
                add("action", JsonObject().apply { addProperty("type", "string"); addProperty("enum", com.google.gson.JsonArray().apply { listOf("tap_text","read_screen","scroll_down","scroll_up").forEach { add(it) } }) })
                add("target", JsonObject().apply { addProperty("type", "string"); addProperty("description", "Visible text target for tap_text") })
            },
            required = listOf("action")
        ),
        LlmToolDefinition(
            name = "answer_user",
            description = "Use when no Android tool is needed; return the text reply to the user.",
            properties = JsonObject().apply {
                add("text", JsonObject().apply { addProperty("type", "string"); addProperty("description", "The reply to the user") })
            },
            required = listOf("text")
        )
    )

    data class ToolExecutionResult(
        val ok: Boolean,
        val message: String,
        val intent: AssistantIntent? = null,
        val replyText: String? = null
    )

    fun parseArgs(argumentsJson: String): JsonObject? {
        return runCatching { JsonParser.parseString(argumentsJson.ifBlank { "{}" }).asJsonObject }.getOrNull()
    }

    fun intentForTool(name: String, argumentsJson: String): Result<AssistantIntent> {
        val args = parseArgs(argumentsJson) ?: return Result.failure(IllegalArgumentException("Invalid tool arguments JSON"))
        return runCatching {
            when (name) {
                "control_flashlight" -> {
                    val enabled = if (args.has("enabled") && args.get("enabled").isJsonPrimitive) args.get("enabled").asBoolean else error("enabled is required")
                    AssistantIntent.Flashlight(enabled)
                }
                "launch_app" -> {
                    val app = args.get("app_name")?.asString?.trim().orEmpty()
                    require(app.isNotBlank()) { "app_name is required" }
                    // reuse existing safe normalization by parsing "open <app>" if known, else LaunchAppByName
                    val parsed = IntentParser.parse("open $app")
                    if (parsed is AssistantIntent.LaunchAppByName || parsed is AssistantIntent.OpenYouTube || parsed is AssistantIntent.OpenInstagram || parsed is AssistantIntent.OpenInstagramReels) parsed
                    else AssistantIntent.LaunchAppByName(app)
                }
                "open_android_settings" -> when (args.get("target")?.asString?.trim()?.lowercase()) {
                    "wifi" -> AssistantIntent.OpenWifiSettings
                    "bluetooth" -> AssistantIntent.OpenBluetoothSettings
                    "main", "settings" -> AssistantIntent.LaunchAppByName("Settings")
                    else -> error("Unsupported settings target")
                }
                "adjust_volume" -> when (args.get("action")?.asString?.trim()?.lowercase()) {
                    "up" -> AssistantIntent.IncreaseVolume
                    "down" -> AssistantIntent.DecreaseVolume
                    "mute" -> AssistantIntent.MuteMedia
                    else -> error("Unsupported volume action")
                }
                "adjust_brightness" -> when (args.get("action")?.asString?.trim()?.lowercase()) {
                    "up" -> AssistantIntent.IncreaseBrightness
                    "down" -> AssistantIntent.DecreaseBrightness
                    else -> error("Unsupported brightness action")
                }
                "screen_action" -> when (args.get("action")?.asString?.trim()?.lowercase()) {
                    "read_screen" -> AssistantIntent.AccessibilityReadScreen
                    "scroll_down" -> AssistantIntent.AccessibilityScrollDown
                    "scroll_up" -> AssistantIntent.AccessibilityScrollUp
                    "tap_text" -> {
                        val target = args.get("target")?.asString?.trim().orEmpty()
                        require(target.isNotBlank()) { "target is required for tap_text" }
                        val blocked = listOf("pay","send","delete","buy","purchase")
                        val t = target.lowercase()
                        require(blocked.none { t == it || t.startsWith("$it ") }) { "Sensitive target requires confirmation" }
                        AssistantIntent.AccessibilityTapText(target)
                    }
                    else -> error("Unsupported screen action")
                }
                "answer_user" -> {
                    val text = args.get("text")?.asString?.trim().orEmpty()
                    require(text.isNotBlank()) { "text is required" }
                    AssistantIntent.None // handled specially
                }
                else -> error("Unknown tool: $name")
            }
        }
    }
}
