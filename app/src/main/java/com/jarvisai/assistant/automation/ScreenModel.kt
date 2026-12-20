package com.jarvisai.assistant.automation

/**
 * One visible UI element captured from the accessibility tree (S16.1/S16.2).
 * Sensitive text is never stored: [text] is already redacted by the capture layer.
 */
data class ScreenElement(
    val text: String = "",
    val contentDescription: String = "",
    val className: String = "",
    val viewId: String = "",
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val password: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0
) {
    val label: String
        get() = text.ifBlank { contentDescription }.trim()

    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

/** Structured understanding of the currently visible screen. */
data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val elements: List<ScreenElement>,
    val capturedAtMillis: Long
) {
    val sensitiveFields: List<ScreenElement>
        get() = elements.filter { it.password }

    fun matches(query: String): List<ScreenElement> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        return elements.filter { element ->
            val label = "${element.text} ${element.contentDescription} ${element.viewId}".lowercase()
            label.contains(q)
        }
    }

    /** Short, privacy-safe description for the assistant / logs. */
    fun summarize(maxElements: Int = 20): String {
        val visible = elements.map { it.label }.filter { it.isNotBlank() }.distinct().take(maxElements)
        val header = if (appLabel.isBlank()) packageName else "$appLabel ($packageName)"
        return buildString {
            append("Screen: ").append(header)
            if (sensitiveFields.isNotEmpty()) append(" · sensitive fields present (content withheld)")
            if (visible.isNotEmpty()) {
                append(" · visible: ").append(visible.joinToString(" | "))
            }
        }
    }
}
