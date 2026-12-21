package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy

/**
 * Production screen-grounded action planner (S16 re-planning).
 *
 * Generates a NEW [AssistantIntent] list from the remaining task plan and a
 * fresh [ScreenSnapshot], using only real, currently observed accessibility
 * elements. Every target-based action is rebound to the actual observed
 * element label (never invented). Plans that are empty, protected,
 * sensitive/confirmation-gated, or contain missing/ambiguous/secure targets
 * are rejected (null). The full replacement plan is validated with
 * [ScreenCommandPlanner.issueFor] before being returned.
 */
object ScreenGroundedPlanner {

    fun plan(remaining: List<AssistantIntent>, snapshot: ScreenSnapshot?): List<AssistantIntent>? {
        if (remaining.isEmpty()) return null
        val snap = snapshot ?: return null
        val context = ScreenContext.from(snap)
        if (context.protectedScreen) return null
        // Never auto-replan dangerous side-effect actions (messages/calls/payments etc).
        if (remaining.any { isDangerousSideEffect(it) }) return null

        val rebound = mutableListOf<AssistantIntent>()
        for (intent in remaining) {
            val mapped = rebind(intent, snap) ?: return null
            rebound += mapped
        }
        if (rebound.isEmpty()) return null
        // Final whole-plan validation against the fresh screen context.
        if (ScreenCommandPlanner.issueFor(rebound, context) != null) return null
        // A plan identical to the remaining plan is not a useful replan.
        if (rebound == remaining) return null
        return rebound
    }

    private fun rebind(intent: AssistantIntent, snapshot: ScreenSnapshot): AssistantIntent? {
        return when (intent) {
        is AssistantIntent.AccessibilityTapText -> {
            val el = uniqueElement(snapshot, intent.target) ?: return null
            intent.copy(target = el.label)
        }
        is AssistantIntent.AccessibilityLongPressText -> {
            val el = uniqueElement(snapshot, intent.target) ?: return null
            intent.copy(target = el.label)
        }
        is AssistantIntent.AccessibilityFindText -> {
            // Find may refer to text not uniquely clickable; accept a unique visible match.
            val el = uniqueElement(snapshot, intent.query) ?: return null
            intent.copy(query = el.label)
        }
        is AssistantIntent.AccessibilityTypeText -> {
            // Reject if any secure editable field is present; ScreenCommandPlanner also enforces this.
            if (snapshot.elements.any { it.editable && it.password }) return null
            intent
        }
        else -> {
            // Non-targeted actions pass through; dangerous side-effect actions are never auto-replanned.
            if (isDangerousSideEffect(intent)) null else intent
        }
        }
    }

    private fun uniqueElement(snapshot: ScreenSnapshot, query: String): ScreenElement? {
        return when (val r = ScreenTargetResolver.resolve(snapshot, query)) {
            is ScreenTargetResult.Unique -> r.element
            else -> null
        }
    }

    /** Actions that must never be auto-replanned/retried due to side-effect risk. */
    private fun isDangerousSideEffect(intent: AssistantIntent): Boolean {
        return intent is AssistantIntent.CallContactConfirm ||
            intent is AssistantIntent.SendSmsConfirm ||
            intent is AssistantIntent.WhatsAppVideoCallConfirm ||
            intent is AssistantIntent.WhatsAppMessageConfirm ||
            intent is AssistantIntent.EmailConfirm
    }

    private fun isSensitive(intent: AssistantIntent): Boolean = isDangerousSideEffect(intent) ||
        DeviceActionPolicy.requiresConfirmation(intent)
}
