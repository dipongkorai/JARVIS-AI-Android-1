package com.jarvisai.assistant

import com.jarvisai.assistant.services.AssistantServiceState
import com.jarvisai.assistant.ui.components.VoiceConsoleTone
import com.jarvisai.assistant.ui.components.VoiceConsoleUi
import com.jarvisai.assistant.voice.VoiceSessionPhase
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceConsoleUiTest {

    @Test
    fun errorHasHighestPriority() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = true,
            isSpeaking = true,
            isGenerating = true,
            isListening = true,
            sessionPhase = VoiceSessionPhase.LISTENING,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("ERROR", phase.label)
        assertEquals(VoiceConsoleTone.ALERT, phase.tone)
    }

    @Test
    fun speakingBeatsThinkingAndListening() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = true,
            isGenerating = true,
            isListening = true,
            sessionPhase = VoiceSessionPhase.SPEAKING,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("SPEAKING", phase.label)
        assertEquals(VoiceConsoleTone.SPEAKING, phase.tone)
    }

    @Test
    fun thinkingBeatsListening() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = false,
            isGenerating = true,
            isListening = true,
            sessionPhase = VoiceSessionPhase.PROCESSING,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("THINKING", phase.label)
    }

    @Test
    fun listeningMapsToActive() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = false,
            isGenerating = false,
            isListening = true,
            sessionPhase = VoiceSessionPhase.LISTENING,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("LISTENING", phase.label)
        assertEquals(VoiceConsoleTone.ACTIVE, phase.tone)
    }

    @Test
    fun processingSessionShownWhenNotActivelyListening() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = false,
            isGenerating = false,
            isListening = false,
            sessionPhase = VoiceSessionPhase.PROCESSING,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("PROCESSING", phase.label)
        assertEquals(VoiceConsoleTone.THINKING, phase.tone)
    }

    @Test
    fun wakeRunningShownAsReadyWhenIdle() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = false,
            isGenerating = false,
            isListening = false,
            sessionPhase = VoiceSessionPhase.IDLE,
            wakeState = AssistantServiceState.RUNNING
        )
        assertEquals("WAKE READY", phase.label)
        assertEquals(VoiceConsoleTone.READY, phase.tone)
    }

    @Test
    fun pausedAndPermissionStatesAreExplicit() {
        val paused = VoiceConsoleUi.resolvePhase(false, false, false, false, VoiceSessionPhase.IDLE, AssistantServiceState.PAUSED)
        val perm = VoiceConsoleUi.resolvePhase(false, false, false, false, VoiceSessionPhase.IDLE, AssistantServiceState.PERMISSION_REQUIRED)
        assertEquals("PAUSED", paused.label)
        assertEquals("PERMISSION", perm.label)
        assertEquals(VoiceConsoleTone.ALERT, perm.tone)
    }

    @Test
    fun idleWhenNoSignals() {
        val phase = VoiceConsoleUi.resolvePhase(
            hasError = false,
            isSpeaking = false,
            isGenerating = false,
            isListening = false,
            sessionPhase = VoiceSessionPhase.IDLE,
            wakeState = AssistantServiceState.STOPPED
        )
        assertEquals("IDLE", phase.label)
        assertEquals(VoiceConsoleTone.NEUTRAL, phase.tone)
    }

    @Test
    fun micLabelReflectsActualListeningFlag() {
        assertEquals("MIC ON", VoiceConsoleUi.micLabel(true))
        assertEquals("MIC OFF", VoiceConsoleUi.micLabel(false))
    }
}
