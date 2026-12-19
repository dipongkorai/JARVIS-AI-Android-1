package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.VisionConsoleTone
import com.jarvisai.assistant.ui.components.VisionConsoleUi
import org.junit.Assert.assertEquals
import org.junit.Test

class VisionConsoleUiTest {

    @Test
    fun cameraPhase_reflectsPermissionDenied() {
        val phase = VisionConsoleUi.cameraPhase(permissionGranted = false, cameraActive = false, hasIssue = false)
        assertEquals("PERMISSION", phase.label)
        assertEquals(VisionConsoleTone.ALERT, phase.tone)
    }

    @Test
    fun cameraPhase_reflectsActiveCamera() {
        val phase = VisionConsoleUi.cameraPhase(permissionGranted = true, cameraActive = true, hasIssue = false)
        assertEquals("CAMERA ON", phase.label)
        assertEquals(VisionConsoleTone.ACTIVE, phase.tone)
    }

    @Test
    fun cameraPhase_reflectsUnavailableWhenNotActiveWithIssue() {
        val phase = VisionConsoleUi.cameraPhase(permissionGranted = true, cameraActive = false, hasIssue = true)
        assertEquals("UNAVAILABLE", phase.label)
        assertEquals(VisionConsoleTone.ALERT, phase.tone)
    }

    @Test
    fun cameraPhase_reflectsIssueWhileActive() {
        val phase = VisionConsoleUi.cameraPhase(permissionGranted = true, cameraActive = true, hasIssue = true)
        assertEquals("ISSUE", phase.label)
        assertEquals(VisionConsoleTone.ALERT, phase.tone)
    }

    @Test
    fun cameraPhase_reflectsOffWhenIdle() {
        val phase = VisionConsoleUi.cameraPhase(permissionGranted = true, cameraActive = false, hasIssue = false)
        assertEquals("CAMERA OFF", phase.label)
        assertEquals(VisionConsoleTone.NEUTRAL, phase.tone)
    }

    @Test
    fun analysisPhase_onlyOnWhenCameraActiveAndGranted() {
        assertEquals("ANALYSIS ON", VisionConsoleUi.analysisPhase(cameraActive = true, permissionGranted = true).label)
        assertEquals("ANALYSIS OFF", VisionConsoleUi.analysisPhase(cameraActive = false, permissionGranted = true).label)
        assertEquals("ANALYSIS OFF", VisionConsoleUi.analysisPhase(cameraActive = true, permissionGranted = false).label)
    }

    @Test
    fun micAndCuePhases_reflectActualState() {
        assertEquals("MIC ON", VisionConsoleUi.micPhase(true).label)
        assertEquals("MIC OFF", VisionConsoleUi.micPhase(false).label)
        assertEquals("CUES ON", VisionConsoleUi.cuePhase(voiceCuesEnabled = true, cameraActive = true).label)
        assertEquals("CUES PENDING", VisionConsoleUi.cuePhase(voiceCuesEnabled = true, cameraActive = false).label)
        assertEquals("CUES OFF", VisionConsoleUi.cuePhase(voiceCuesEnabled = false, cameraActive = true).label)
    }
}
