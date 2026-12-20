package com.jarvisai.assistant.automation

import android.content.Intent
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-local trust gate for sensitive action requests delivered via Intent extras.
 *
 * External apps can target MainActivity, but they cannot mint/know a process-local token.
 * Tokens are one-time and expire quickly; payloads are size-bounded and kind-validated.
 * This is defense-in-depth only: sensitive actions still require explicit in-app confirmation.
 */
object InternalActionRequestGate {
    private const val EXTRA_INTERNAL_TOKEN = "com.jarvisai.assistant.extra.INTERNAL_ACTION_TOKEN"
    private const val MAX_TARGET_CHARS = 160
    private const val MAX_BODY_CHARS = 1000
    private const val MAX_KIND_CHARS = 40
    private const val TTL_MILLIS = 5 * 60 * 1000L

    private data class Entry(val createdAtMillis: Long)

    private val tokens = ConcurrentHashMap<String, Entry>()

    fun attach(intent: Intent, nowMillis: Long = System.currentTimeMillis()): Intent {
        prune(nowMillis)
        val token = UUID.randomUUID().toString()
        tokens[token] = Entry(createdAtMillis = nowMillis)
        intent.putExtra(EXTRA_INTERNAL_TOKEN, token)
        return intent
    }

    /** Consumes token on success/failure attempt to prevent replay. */
    fun consume(intent: Intent, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val token = intent.getStringExtra(EXTRA_INTERNAL_TOKEN)?.trim().orEmpty()
        intent.removeExtra(EXTRA_INTERNAL_TOKEN)
        if (token.isEmpty()) return false
        val entry = tokens.remove(token) ?: return false
        prune(nowMillis)
        return nowMillis - entry.createdAtMillis in 0..TTL_MILLIS
    }

    fun isAllowedKind(kind: String): Boolean = kind.length <= MAX_KIND_CHARS && kind in ALLOWED_KINDS

    fun sanitizeTarget(value: String?): String? = sanitize(value, MAX_TARGET_CHARS)

    fun sanitizeBody(value: String?): String = sanitize(value, MAX_BODY_CHARS).orEmpty()

    private fun sanitize(value: String?, maxChars: Int): String? {
        val clean = value?.replace('\u0000', ' ')?.trim()?.take(maxChars).orEmpty()
        return clean.ifBlank { null }
    }

    private fun prune(nowMillis: Long) {
        tokens.entries.removeIf { nowMillis - it.value.createdAtMillis > TTL_MILLIS || tokens.size > 32 }
    }

    private val ALLOWED_KINDS = setOf(
        "call",
        "sms",
        "whatsapp_call",
        "whatsapp_message",
        "email",
        "calendar_create"
    )
}
