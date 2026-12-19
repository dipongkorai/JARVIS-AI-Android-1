package com.jarvisai.assistant.ui.components

import androidx.compose.ui.graphics.Color
import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.ui.theme.JarvisColors
import com.jarvisai.assistant.voice.VoiceSessionPhase

enum class VoiceConsoleTone { NEUTRAL, ACTIVE, SPEAKING, THINKING, ALERT, READY, PAUSED }

data class VoiceConsolePhase(
    val label: String,
    val tone: VoiceConsoleTone
) {
    val color: Color get() = when (tone) {
        VoiceConsoleTone.ACTIVE -> JarvisColors.BrainListening
        VoiceConsoleTone.SPEAKING -> JarvisColors.BrainSpeaking
        VoiceConsoleTone.THINKING -> JarvisColors.BrainThinking
        VoiceConsoleTone.ALERT -> JarvisColors.DangerRed
        VoiceConsoleTone.PAUSED -> JarvisColors.BrainPaused
        VoiceConsoleTone.READY -> JarvisColors.NeonCyan
        VoiceConsoleTone.NEUTRAL -> JarvisColors.BrainIdle
    }
}

object VoiceConsoleUi {
    fun resolvePhase(
        hasError: Boolean,
        isSpeaking: Boolean,
        isGenerating: Boolean,
        isListening: Boolean,
        sessionPhase: VoiceSessionPhase,
        wakeState: AssistantServiceState
    ): VoiceConsolePhase = when {
        hasError -> VoiceConsolePhase("ERROR", VoiceConsoleTone.ALERT)
        isSpeaking -> VoiceConsolePhase("SPEAKING", VoiceConsoleTone.SPEAKING)
        isGenerating -> VoiceConsolePhase("THINKING", VoiceConsoleTone.THINKING)
        isListening -> VoiceConsolePhase("LISTENING", VoiceConsoleTone.ACTIVE)
        sessionPhase == VoiceSessionPhase.PROCESSING -> VoiceConsolePhase("PROCESSING", VoiceConsoleTone.THINKING)
        wakeState == AssistantServiceState.RUNNING -> VoiceConsolePhase("WAKE READY", VoiceConsoleTone.READY)
        wakeState == AssistantServiceState.PAUSED -> VoiceConsolePhase("PAUSED", VoiceConsoleTone.PAUSED)
        wakeState == AssistantServiceState.ERROR -> VoiceConsolePhase("ERROR", VoiceConsoleTone.ALERT)
        wakeState == AssistantServiceState.PERMISSION_REQUIRED -> VoiceConsolePhase("PERMISSION", VoiceConsoleTone.ALERT)
        else -> VoiceConsolePhase("IDLE", VoiceConsoleTone.NEUTRAL)
    }

    fun micLabel(isListening: Boolean): String = if (isListening) "MIC ON" else "MIC OFF"
}
