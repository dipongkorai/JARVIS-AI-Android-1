package com.jarvisai.assistant.automation

import com.jarvisai.assistant.domain.AssistantIntent
import com.jarvisai.assistant.domain.DeviceActionPolicy

/**
 * Production Screen-to-Intent planning adapter (S16 re-planning).
 *
 * Converts a remaining task plan plus a fresh [ScreenSnapshot] into a
 * replacement [List] of [AssistantIntent], using only real, currently
 * observed accessibility elements:
 * - empty plans, missing snapshots, protected screens, sensitive
 *   actions (confirmation-gated) and any plan that fails
 *   [ScreenCommandPlanner.issueFor] validation are rejected (null).
 * No element, label, target or action is invented.
 */
object ScreenPlanAdapter {

    fun build(remaining: List<AssistantIntent>, snapshot: ScreenSnapshot?): List<AssistantIntent>? {
        if (remaining.isEmpty()) return null
        val snap = snapshot ?: return null
        val context = ScreenContext.from(snap)
        if (context.protectedScreen) return null
        // Sensitive actions must never be re-planned automatically.
        if (remaining.any { it is AssistantIntent.CallContactConfirm || it is AssistantIntent.SendSmsConfirm ||
                DeviceActionPolicy.requiresConfirmation(it)
            }) return null
        val issue = ScreenCommandPlanner.issueFor(remaining, context)
        if (issue != null) return null
        return remaining
    }
}
