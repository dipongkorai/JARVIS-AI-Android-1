package com.jarvisai.assistant.ui.components

enum class VisionConsoleTone { NEUTRAL, ACTIVE, ALERT, READY, MUTED }

data class VisionConsolePhase(
    val label: String,
    val tone: VisionConsoleTone
)

object VisionConsoleUi {
    fun cameraPhase(
        permissionGranted: Boolean,
        cameraActive: Boolean,
        hasIssue: Boolean
    ): VisionConsolePhase = when {
        !permissionGranted -> VisionConsolePhase("PERMISSION", VisionConsoleTone.ALERT)
        hasIssue && !cameraActive -> VisionConsolePhase("UNAVAILABLE", VisionConsoleTone.ALERT)
        hasIssue && cameraActive -> VisionConsolePhase("ISSUE", VisionConsoleTone.ALERT)
        cameraActive -> VisionConsolePhase("CAMERA ON", VisionConsoleTone.ACTIVE)
        else -> VisionConsolePhase("CAMERA OFF", VisionConsoleTone.NEUTRAL)
    }

    fun analysisPhase(cameraActive: Boolean, permissionGranted: Boolean): VisionConsolePhase = when {
        cameraActive && permissionGranted -> VisionConsolePhase("ANALYSIS ON", VisionConsoleTone.READY)
        else -> VisionConsolePhase("ANALYSIS OFF", VisionConsoleTone.MUTED)
    }

    fun micPhase(micListening: Boolean): VisionConsolePhase =
        if (micListening) VisionConsolePhase("MIC ON", VisionConsoleTone.ACTIVE)
        else VisionConsolePhase("MIC OFF", VisionConsoleTone.MUTED)

    fun cuePhase(voiceCuesEnabled: Boolean, cameraActive: Boolean): VisionConsolePhase = when {
        voiceCuesEnabled && cameraActive -> VisionConsolePhase("CUES ON", VisionConsoleTone.READY)
        voiceCuesEnabled -> VisionConsolePhase("CUES PENDING", VisionConsoleTone.MUTED)
        else -> VisionConsolePhase("CUES OFF", VisionConsoleTone.MUTED)
    }

    fun cloudPhase(consentGranted: Boolean, busy: Boolean): VisionConsolePhase = when {
        busy -> VisionConsolePhase("CLOUD ANALYZING", VisionConsoleTone.ACTIVE)
        consentGranted -> VisionConsolePhase("CLOUD CONSENTED", VisionConsoleTone.READY)
        else -> VisionConsolePhase("ON-DEVICE ONLY", VisionConsoleTone.NEUTRAL)
    }
}
