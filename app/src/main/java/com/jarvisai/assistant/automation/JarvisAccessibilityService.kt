package com.jarvisai.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-consented Accessibility Service providing system global actions
 * (screenshot on API 28+, power menu dialog, navigation back/home).
 * Does not automate private third-party UI scraping without user initiation.
 */
class JarvisAccessibilityService : AccessibilityService() {

    private data class WhatsAppDraft(
        val contact: String,
        val body: String,
        var step: DraftStep,
        val startedAt: Long = System.currentTimeMillis()
    )

    private enum class DraftStep { FIND_SEARCH, SEARCH_FIELD, CONTACT_RESULT, CHAT_COMPOSER }
    private var whatsappDraft: WhatsAppDraft? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val draft = whatsappDraft ?: return
        if (event?.packageName?.toString() !in WHATSAPP_PACKAGES) return
        if (System.currentTimeMillis() - draft.startedAt > DRAFT_TIMEOUT_MS) {
            whatsappDraft = null
            Toast.makeText(this, "JARVIS stopped: WhatsApp draft setup timed out.", Toast.LENGTH_LONG).show()
            return
        }
        val root = rootInActiveWindow ?: return
        when (draft.step) {
            DraftStep.FIND_SEARCH -> {
                val search = findNodes(root) { node ->
                    val label = "${node.text ?: ""} ${node.contentDescription ?: ""}".lowercase()
                    node.isClickable && ("search" in label || "সার্চ" in label)
                }.firstOrNull()
                if (search?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    draft.step = DraftStep.SEARCH_FIELD
                }
            }
            DraftStep.SEARCH_FIELD -> {
                val field = findNodes(root) { it.isEditable }.firstOrNull()
                if (field != null && setText(field, draft.contact)) {
                    draft.step = DraftStep.CONTACT_RESULT
                }
            }
            DraftStep.CONTACT_RESULT -> {
                val matches = findNodes(root) { node ->
                    node.className?.toString()?.contains("EditText", ignoreCase = true) != true &&
                        node.text?.toString()?.trim()?.equals(draft.contact, ignoreCase = true) == true
                }
                val result = matches.firstOrNull()
                if (result != null && clickNodeOrParent(result)) {
                    draft.step = DraftStep.CHAT_COMPOSER
                }
            }
            DraftStep.CHAT_COMPOSER -> {
                val composer = findNodes(root) { node ->
                    if (!node.isEditable) return@findNodes false
                    val label = "${node.text ?: ""} ${node.contentDescription ?: ""} ${node.hintText ?: ""} ${node.viewIdResourceName ?: ""}"
                        .lowercase()
                    "message" in label || "entry" in label || "বার্তা" in label
                }.firstOrNull()
                if (composer != null && setText(composer, draft.body)) {
                    whatsappDraft = null
                    Toast.makeText(
                        this,
                        "Draft prepared. Check the contact and message in WhatsApp, then tap Send.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    /** Called only after the user reviews and confirms the exact contact and message in JARVIS. */
    fun openWhatsAppDraft(contact: String, body: String): AutomationOutcome {
        if (whatsappDraft != null) return AutomationOutcome(false, "A WhatsApp draft is already being prepared.")
        val launch = WHATSAPP_PACKAGES.asSequence()
            .mapNotNull { packageName -> packageManager.getLaunchIntentForPackage(packageName) }
            .firstOrNull()
            ?: return AutomationOutcome(false, "WhatsApp or WhatsApp Business is not installed.")
        whatsappDraft = WhatsAppDraft(contact, body, DraftStep.FIND_SEARCH)
        return runCatching {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
            AutomationOutcome(
                true,
                "Opening WhatsApp to prepare a message to $contact. Review the contact and text, then tap Send in WhatsApp."
            )
        }.getOrElse { error ->
            whatsappDraft = null
            AutomationOutcome(false, "Could not open WhatsApp: ${error.message}")
        }
    }

    private fun setText(node: AccessibilityNodeInfo, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var candidate: AccessibilityNodeInfo? = node
        while (candidate != null) {
            if (candidate.isClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            candidate = candidate.parent
        }
        return false
    }

    private fun findNodes(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo) {
            if (predicate(node)) found += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(::visit)
        }
        visit(root)
        return found
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        _connected.value = false
        super.onDestroy()
    }

    fun takeSystemScreenshot(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } else {
            false
        }
    }

    fun openSystemPowerDialog(): Boolean = performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)

    fun navigateHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun navigateBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    companion object {
        private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        private const val DRAFT_TIMEOUT_MS = 45_000L
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()
    }
}
