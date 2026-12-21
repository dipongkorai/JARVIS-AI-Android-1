package com.jarvisai.assistant.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionControllerTest {

    @Test
    fun startMovesToIdle() {
        val snap = VoiceSessionController.start(sessionId = 1L, detail = "start")
        assertEquals(VoiceSessionState.IDLE, snap.state)
        assertEquals(1L, snap.sessionId)
    }

    @Test
    fun listeningCanTransitionToHearingThinkingSpeaking() {
        VoiceSessionController.start(sessionId = 2L, detail = "start")
        assertEquals(VoiceSessionState.LISTENING, VoiceSessionController.transition(VoiceSessionState.LISTENING).state)
        assertEquals(VoiceSessionState.HEARING, VoiceSessionController.transition(VoiceSessionState.HEARING).state)
        assertEquals(VoiceSessionState.THINKING, VoiceSessionController.transition(VoiceSessionState.THINKING).state)
        assertEquals(VoiceSessionState.SPEAKING, VoiceSessionController.transition(VoiceSessionState.SPEAKING).state)
    }

    @Test
    fun stoppedRejectsListeningWithoutForce() {
        VoiceSessionController.transition(VoiceSessionState.STOPPED, force = true, detail = "stopped")
        val snap = VoiceSessionController.transition(VoiceSessionState.LISTENING)
        assertEquals(VoiceSessionState.STOPPED, snap.state)
        assertFalse(VoiceSessionController.canTransition(VoiceSessionState.STOPPED, VoiceSessionState.LISTENING))
    }

    @Test
    fun pauseAndErrorAreAllowed() {
        VoiceSessionController.start(sessionId = 3L, detail = "start")
        assertTrue(VoiceSessionController.canTransition(VoiceSessionState.IDLE, VoiceSessionState.PAUSED))
        assertTrue(VoiceSessionController.canTransition(VoiceSessionState.LISTENING, VoiceSessionState.ERROR))
    }
}
