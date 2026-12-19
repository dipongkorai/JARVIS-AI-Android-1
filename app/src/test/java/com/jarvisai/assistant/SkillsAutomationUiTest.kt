package com.jarvisai.assistant

import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillCenterMetrics
import com.jarvisai.assistant.domain.skills.SkillExecutionRecord
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillPermission
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import com.jarvisai.assistant.ui.components.SkillAvailability
import com.jarvisai.assistant.ui.components.SkillsAutomationUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillsAutomationUiTest {

    private fun manifest(
        name: String = "demo-skill",
        tools: List<SkillTool> = listOf(SkillTool.OPEN_APP),
        permissions: List<SkillPermission> = listOf(SkillPermission.LAUNCH_APPS)
    ) = SkillManifest(
        name = name,
        description = "desc",
        version = SkillVersion(1, 0, 0),
        author = "tester",
        license = "MIT",
        source = "https://example.com/repo",
        permissions = permissions,
        tools = tools,
        instructions = "Do safe things"
    )

    private fun installed(enabled: Boolean, manifest: SkillManifest = manifest()) = InstalledSkill(
        id = manifest.id,
        manifest = manifest,
        sourceCommit = "abc1234",
        installPath = "/tmp/demo",
        manifestSha256 = "hash",
        enabled = enabled,
        installedAt = 1L,
        updatedAt = 2L
    )

    @Test
    fun skillState_mapsEnabledDisabledAndNoTools() {
        val enabled = SkillsAutomationUi.skillState(installed(enabled = true))
        val disabled = SkillsAutomationUi.skillState(installed(enabled = false))
        val noTools = SkillsAutomationUi.skillState(installed(enabled = true, manifest = manifest(tools = emptyList(), permissions = emptyList())))

        assertEquals(SkillAvailability.ENABLED, enabled.availability)
        assertEquals("ENABLED", enabled.label)
        assertEquals(SkillAvailability.DISABLED, disabled.availability)
        assertEquals(SkillAvailability.NO_TOOLS, noTools.availability)
        assertTrue(noTools.detail.contains("no executable tools", ignoreCase = true))
    }

    @Test
    fun permissionRequired_reflectsManifestPermissions() {
        assertTrue(SkillsAutomationUi.permissionRequired(installed(true)))
        assertFalse(SkillsAutomationUi.permissionRequired(installed(true, manifest(tools = emptyList(), permissions = emptyList()))))
    }

    @Test
    fun outcomeTone_mapsSuccessFailureWarningAndMuted() {
        assertEquals("success", SkillsAutomationUi.outcomeTone("success"))
        assertEquals("success", SkillsAutomationUi.outcomeTone("update_success"))
        assertEquals("failed", SkillsAutomationUi.outcomeTone("failed_runtime"))
        assertEquals("failed", SkillsAutomationUi.outcomeTone("update_invalid"))
        assertEquals("warning", SkillsAutomationUi.outcomeTone("confirmation_required"))
        assertEquals("warning", SkillsAutomationUi.outcomeTone("denied"))
        assertEquals("warning", SkillsAutomationUi.outcomeTone("cancelled"))
        assertEquals("muted", SkillsAutomationUi.outcomeTone("unsupported"))
    }

    @Test
    fun metricsFrom_countsEnabledDisabledActionsPermissionsAndRecent() {
        val enabled = installed(true, manifest(name = "alpha", tools = listOf(SkillTool.OPEN_APP), permissions = listOf(SkillPermission.LAUNCH_APPS)))
        val disabled = installed(false, manifest(name = "beta", tools = listOf(SkillTool.SAVE_NOTE), permissions = listOf(SkillPermission.NOTES)))
        val now = 10L * 24 * 60 * 60 * 1000
        val metrics = SkillCenterMetrics.from(listOf(enabled, disabled), emptyList(), now)

        assertEquals(2, metrics.totalInstalled)
        assertEquals(1, metrics.enabled)
        assertEquals(1, metrics.disabled)
        assertEquals(1, metrics.availableActions) // only enabled skill contributes actions
        assertEquals(2, metrics.declaredPermissions)
        assertEquals(2, metrics.unverifiedLicenses)
    }

    @Test
    fun activityOf_mapsExecutionOutcomes() {
        val counts = SkillCenterMetrics.activityOf(
            listOf(
                SkillExecutionRecord("a", "success", 1L),
                SkillExecutionRecord("a", "failed_runtime", 2L),
                SkillExecutionRecord("a", "denied", 3L),
                SkillExecutionRecord("a", "confirmation_required", 4L),
                SkillExecutionRecord("a", "cancelled", 5L),
                SkillExecutionRecord("a", "unsupported", 6L),
                SkillExecutionRecord("a", "update_success", 7L)
            )
        )
        assertEquals(2, counts.success)
        assertEquals(1, counts.failed)
        assertEquals(1, counts.denied)
        assertEquals(1, counts.confirmationRequired)
        assertEquals(1, counts.cancelled)
        assertEquals(1, counts.unsupported)
        assertEquals(7, counts.total)
    }
}
