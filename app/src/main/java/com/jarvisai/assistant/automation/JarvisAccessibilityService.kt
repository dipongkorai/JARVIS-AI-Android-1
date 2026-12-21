package com.jarvisai.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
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

    private var hadConnected = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
        com.jarvisai.assistant.services.LifecycleDiagnostics.record(
            "AccessibilityService",
            if (hadConnected) "reconnected" else "connected"
        )
        hadConnected = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        com.jarvisai.assistant.services.LifecycleDiagnostics.record("AccessibilityService", "unbound/disconnected")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString().orEmpty()
        if (pkg.isNotBlank()) _foregroundPackage.value = pkg

        // Screen-observation privacy guard: pause capture on protected screens.
        if (pkg.isNotBlank()) {
            val eventText = event?.text?.joinToString(" ").orEmpty()
            val protectedApp = SensitiveScreenPolicy.isProtectedPackage(pkg)
            val protectedWording = SensitiveScreenPolicy.containsSensitiveWording(eventText)
            com.jarvisai.assistant.services.ScreenCaptureBus.setProtectedScreen(protectedApp || protectedWording)
            if (protectedApp || protectedWording) {
                com.jarvisai.assistant.services.ScreenCaptureBus.setState(ScreenCaptureState.PAUSED)
            } else if (com.jarvisai.assistant.services.ScreenCaptureBus.state.value == ScreenCaptureState.PAUSED) {
                com.jarvisai.assistant.services.ScreenCaptureBus.setState(ScreenCaptureState.CAPTURING)
            }
        }

        val draft = whatsappDraft ?: return
        if (pkg !in WHATSAPP_PACKAGES) return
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

    private fun longPressNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var candidate: AccessibilityNodeInfo? = node
        while (candidate != null) {
            if (candidate.isLongClickable && candidate.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true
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
        com.jarvisai.assistant.services.LifecycleDiagnostics.record("AccessibilityService", "onDestroy")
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

    fun readVisibleText(maxItems: Int = 40): AccessibilityActionResult {
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active window is available to read.")
        val texts = LinkedHashSet<String>()
        fun visit(node: AccessibilityNodeInfo) {
            if (texts.size >= maxItems) return
            val isSensitive = node.isPassword || (node.isEditable && looksSensitive(node))
            if (!isSensitive) {
                val t = node.text?.toString()?.trim().orEmpty()
                val d = node.contentDescription?.toString()?.trim().orEmpty()
                listOf(t, d).forEach { value ->
                    if (value.isNotBlank() && value.length <= 120 && !looksSensitiveText(value)) texts.add(value)
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let(::visit)
                if (texts.size >= maxItems) return
            }
        }
        visit(root)
        if (texts.isEmpty()) return AccessibilityActionResult(false, "No visible non-sensitive text was found.")
        val joined = texts.take(maxItems).joinToString(" • ")
        return AccessibilityActionResult(true, joined)
    }

    /**
     * Structured snapshot of the visible screen (S16.1/S16.2).
     * Sensitive/password text is never copied into the model.
     */
    fun captureScreenModel(maxNodes: Int = 120): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString().orEmpty().ifBlank { _foregroundPackage.value }
        val elements = mutableListOf<ScreenElement>()
        fun visit(node: AccessibilityNodeInfo) {
            if (elements.size >= maxNodes) return
            val sensitive = node.isPassword || (node.isEditable && looksSensitive(node))
            val rect = android.graphics.Rect()
            node.getBoundsInScreen(rect)
            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val hide = sensitive || looksSensitiveText(rawText) || looksSensitiveText(rawDesc)
            elements += ScreenElement(
                text = if (hide) "" else rawText.take(120),
                contentDescription = if (hide) "" else rawDesc.take(120),
                className = node.className?.toString().orEmpty(),
                viewId = node.viewIdResourceName.orEmpty(),
                clickable = node.isClickable,
                editable = node.isEditable,
                password = sensitive,
                left = rect.left,
                top = rect.top,
                right = rect.right,
                bottom = rect.bottom
            )
            for (i in 0 until node.childCount) node.getChild(i)?.let(::visit)
        }
        visit(root)
        return ScreenSnapshot(
            packageName = pkg,
            appLabel = foregroundAppLabel(),
            elements = elements,
            capturedAtMillis = System.currentTimeMillis()
        )
    }

    /** Reports whether a target exists on the current screen; never taps it. */
    fun findByText(query: String): AccessibilityActionResult {
        val snapshot = captureScreenModel()
            ?: return AccessibilityActionResult(false, "No active window is available.")
        SensitiveScreenPolicy.protectionReason(snapshot)?.let {
            return AccessibilityActionResult(false, "Blocked: $it")
        }
        return when (val target = ScreenTargetResolver.resolve(snapshot, query)) {
            is ScreenTargetResult.Unique ->
                AccessibilityActionResult(true, "Found \"$query\" at (${target.element.centerX}, ${target.element.centerY}).")
            is ScreenTargetResult.Ambiguous -> AccessibilityActionResult(
                true,
                "Found ${target.candidates.size} matches for \"$query\": " +
                    target.candidates.map { it.label.ifBlank { it.className } }.joinToString(", ") +
                    ". Please be more specific before acting."
            )
            ScreenTargetResult.NotFound ->
                AccessibilityActionResult(false, "No matching visible element found for \"$query\".")
            is ScreenTargetResult.Blocked ->
                AccessibilityActionResult(false, "Blocked: ${target.reason}")
        }
    }

    fun scroll(forward: Boolean): AccessibilityActionResult {
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active window is available to scroll.")
        val nodes = findNodes(root) { it.isScrollable }
        val target = nodes.lastOrNull() ?: return AccessibilityActionResult(false, "No scrollable element found on screen.")
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val ok = target.performAction(action)
        return AccessibilityActionResult(ok, if (ok) "Scrolled ${if (forward) "down/forward" else "up/backward"}." else "Scroll action was not accepted.")
    }

    fun tapByText(query: String): AccessibilityActionResult =
        actOnResolvedTarget(query, longPress = false)

    fun longPressByText(query: String): AccessibilityActionResult =
        actOnResolvedTarget(query, longPress = true)

    /**
     * Revalidates the target on a fresh snapshot, never guesses between matches,
     * blocks sensitive screens, and verifies the result with a second snapshot.
     */
    private fun actOnResolvedTarget(query: String, longPress: Boolean): AccessibilityActionResult {
        val root = rootInActiveWindow
            ?: return AccessibilityActionResult(false, "No active window is available.")
        val before = captureScreenModel()
            ?: return AccessibilityActionResult(false, "Could not read the current screen.")
        SensitiveScreenPolicy.protectionReason(before)?.let {
            return AccessibilityActionResult(false, "Blocked: $it")
        }
        val verb = if (longPress) "long-press" else "tap"
        return when (val target = ScreenTargetResolver.resolve(before, query)) {
            is ScreenTargetResult.Unique -> {
                val node = findNodeForElement(root, target.element)
                    ?: return AccessibilityActionResult(false, "Target \"$query\" moved or disappeared before $verb. Nothing was done.")
                val accepted = if (longPress) longPressNodeOrParent(node) else clickNodeOrParent(node)
                if (!accepted) {
                    return AccessibilityActionResult(false, "Found \"$query\" but the $verb action was not accepted.")
                }
                val after = captureScreenModel()
                val changed = after != null && ScreenTargetResolver.changedSince(before, after)
                return AccessibilityActionResult(
                    true,
                    if (changed) "Tapped \"$query\" and the screen updated."
                    else "Tapped \"$query\". The screen looks unchanged, so the outcome is unverified."
                )
            }
            is ScreenTargetResult.Ambiguous -> {
                val labels = target.candidates.map { it.label.ifBlank { it.className } }.joinToString(", ")
                AccessibilityActionResult(false, "Multiple matches for \"$query\": $labels. Please be more specific.")
            }
            ScreenTargetResult.NotFound ->
                AccessibilityActionResult(false, "No matching visible element found for \"$query\".")
            is ScreenTargetResult.Blocked ->
                AccessibilityActionResult(false, "Blocked: ${target.reason}")
        }
    }

    private fun findNodeForElement(root: AccessibilityNodeInfo, element: ScreenElement): AccessibilityNodeInfo? =
        findNodes(root) { node ->
            val rect = android.graphics.Rect()
            node.getBoundsInScreen(rect)
            rect.left == element.left && rect.top == element.top &&
                "${node.text ?: ""} ${node.contentDescription ?: ""}".trim() ==
                "${element.text} ${element.contentDescription}".trim()
        }.firstOrNull()

    fun swipe(direction: String): AccessibilityActionResult {
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active window is available.")
        val rect = android.graphics.Rect()
        root.getBoundsInScreen(rect)
        if (rect.width() <= 0 || rect.height() <= 0) return AccessibilityActionResult(false, "Could not determine screen bounds for swipe.")
        val cx = rect.centerX().toFloat()
        val cy = rect.centerY().toFloat()
        val dx = (rect.width() * 0.25f)
        val dy = (rect.height() * 0.25f)
        val (sx, sy, ex, ey) = when (direction.lowercase()) {
            "left" -> listOf(cx + dx, cy, cx - dx, cy)
            "right" -> listOf(cx - dx, cy, cx + dx, cy)
            "up" -> listOf(cx, cy + dy, cx, cy - dy)
            "down" -> listOf(cx, cy - dy, cx, cy + dy)
            else -> return AccessibilityActionResult(false, "Unsupported swipe direction.")
        }
        val path = android.graphics.Path().apply { moveTo(sx, sy); lineTo(ex, ey) }
        val gesture = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        val accepted = dispatchGesture(gesture, null, null)
        return AccessibilityActionResult(
            accepted,
            if (accepted) "Swipe $direction dispatch accepted (gesture completion depends on the foreground app)."
            else "Swipe gesture was not accepted."
        )
    }

    fun typeIntoFocusedField(text: String): AccessibilityActionResult {
        val root = rootInActiveWindow ?: return AccessibilityActionResult(false, "No active window is available.")
        val field = findNodes(root) { it.isFocused && it.isEditable }.firstOrNull()
            ?: findNodes(root) { it.isEditable }.firstOrNull()
            ?: return AccessibilityActionResult(false, "No editable field is available.")
        if (field.isPassword || looksSensitive(field)) {
            return AccessibilityActionResult(false, "Blocked: cannot type into a sensitive/password field.")
        }
        val ok = setText(field, text)
        return AccessibilityActionResult(ok, if (ok) "Typed text into the focused field." else "Could not type into the field.")
    }

    fun foregroundAppLabel(): String {
        val pkg = _foregroundPackage.value
        if (pkg.isBlank()) return "Unknown"
        return runCatching {
            val pm = packageManager
            val appInfo = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }

    private fun looksSensitive(node: AccessibilityNodeInfo): Boolean {
        val label = "${node.viewIdResourceName ?: ""} ${node.hintText ?: ""} ${node.contentDescription ?: ""} ${node.text ?: ""}".lowercase()
        return looksSensitiveText(label)
    }

    private fun looksSensitiveText(text: String): Boolean {
        val l = text.lowercase()
        return listOf("password", "passcode", "otp", "one-time", "verification code", "cvv", "card number", "pin").any { it in l }
    }

    companion object {
        private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
        private const val DRAFT_TIMEOUT_MS = 45_000L
        @Volatile
        var instance: JarvisAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _foregroundPackage = MutableStateFlow("")
        val foregroundPackage: StateFlow<String> = _foregroundPackage.asStateFlow()
    }
}

data class AccessibilityActionResult(val success: Boolean, val message: String)
