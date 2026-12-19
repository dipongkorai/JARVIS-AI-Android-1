package com.jarvisai.assistant.ui.components

import com.jarvisai.assistant.domain.skills.InstalledSkill

enum class SkillAvailability { ENABLED, DISABLED, NO_TOOLS }

data class SkillUiState(
    val availability: SkillAvailability,
    val label: String,
    val detail: String
)

object SkillsAutomationUi {
    fun skillState(skill: InstalledSkill): SkillUiState = when {
        !skill.enabled -> SkillUiState(SkillAvailability.DISABLED, "DISABLED", "Installed but disabled by user")
        skill.manifest.tools.isEmpty() -> SkillUiState(SkillAvailability.NO_TOOLS, "NO TOOLS", "Enabled but declares no executable tools")
        else -> SkillUiState(SkillAvailability.ENABLED, "ENABLED", "Installed and enabled")
    }

    fun permissionRequired(skill: InstalledSkill): Boolean = skill.manifest.permissions.isNotEmpty()

    fun outcomeTone(outcome: String): String {
        val o = outcome.lowercase()
        return when {
            o.startsWith("success") || o.startsWith("update_success") || o == "uninstalled" || o == "update_noop" -> "success"
            o.contains("failed") || o == "update_invalid" || o == "update_rejected" || o == "update_conflict" || o.endsWith("_failed") -> "failed"
            o == "denied" || o == "confirmation_required" || o == "cancelled" -> "warning"
            o == "unsupported" -> "muted"
            else -> "muted"
        }
    }
}
