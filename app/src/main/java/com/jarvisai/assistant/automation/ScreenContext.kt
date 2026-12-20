package com.jarvisai.assistant.automation

/** One visible element handed to the reasoning layer (no sensitive text). */
data class ScreenElementContext(
    val label: String,
    val className: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val secure: Boolean = false,
    val centerX: Int = 0,
    val centerY: Int = 0
)

/**
 * Structured, privacy-safe screen context for the reasoning layer (S16.9).
 * Unlike prompt text, this is a typed model the brain can resolve commands against.
 */
data class ScreenContext(
    val packageName: String,
    val appLabel: String,
    val protectedScreen: Boolean,
    val protectionReason: String?,
    val elements: List<ScreenElementContext>
) {
    companion object {
        fun from(snapshot: ScreenSnapshot): ScreenContext {
            val reason = SensitiveScreenPolicy.protectionReason(snapshot)
            val protected = reason != null
            return ScreenContext(
                packageName = snapshot.packageName,
                appLabel = snapshot.appLabel,
                protectedScreen = protected,
                protectionReason = reason,
                // Withhold every element on a protected screen.
                elements = if (protected) emptyList() else snapshot.elements.map {
                    ScreenElementContext(
                        label = it.label,
                        className = it.className,
                        clickable = it.clickable,
                        editable = it.editable,
                        secure = it.password,
                        centerX = it.centerX,
                        centerY = it.centerY
                    )
                }
            )
        }
    }
}

/**
 * Resolves screen commands against a real [ScreenContext] before anything executes.
 * Returns a clarification/rejection message, or null when the command can proceed.
 */
object ScreenCommandPlanner {

    fun issueFor(actions: List<com.jarvisai.assistant.domain.AssistantIntent>, context: ScreenContext): String? {
        if (context.protectedScreen) {
            return "The current screen is protected (${context.protectionReason}). I will not read or act on it."
        }
        for (action in actions) {
            val query = when (action) {
                is com.jarvisai.assistant.domain.AssistantIntent.AccessibilityTapText -> action.target
                is com.jarvisai.assistant.domain.AssistantIntent.AccessibilityLongPressText -> action.target
                is com.jarvisai.assistant.domain.AssistantIntent.AccessibilityTypeText -> {
                    if (context.elements.any { it.editable && it.secure }) {
                        return "The focused field is secure, so I will not type into it."
                    }
                    null
                }
                else -> null
            } ?: continue

            val q = query.trim().lowercase()
            val matches = context.elements.filter { it.label.lowercase().contains(q) }
            when {
                matches.isEmpty() ->
                    return "I don't see \"$query\" on this screen. Tell me the exact visible label."
                matches.any { it.secure } ->
                    return "\"$query\" is a secure field, so I won't touch it."
                matches.size > 1 ->
                    return "I see ${matches.size} matches for \"$query\": " +
                        matches.take(5).joinToString(", ") { it.label } + ". Which one do you mean?"
            }
        }
        return null
    }
}
