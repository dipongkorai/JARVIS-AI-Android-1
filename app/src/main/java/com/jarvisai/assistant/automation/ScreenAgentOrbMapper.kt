package com.jarvisai.assistant.automation

import com.jarvisai.assistant.ui.components.OrbVisualState

/** Maps a real ScreenAgentState to the existing orb visual and an accessible label (S16.9). */
object ScreenAgentOrbMapper {

    data class OrbPresentation(val visual: OrbVisualState, val label: String)

    fun map(state: ScreenAgentState): OrbPresentation = when (state) {
        ScreenAgentState.IDLE -> OrbPresentation(OrbVisualState.IDLE, "Screen agent idle")
        ScreenAgentState.OBSERVING -> OrbPresentation(OrbVisualState.VISION, "Observing the approved screen")
        ScreenAgentState.UNDERSTANDING -> OrbPresentation(OrbVisualState.ANALYZING, "Understanding the screen")
        ScreenAgentState.PLANNING -> OrbPresentation(OrbVisualState.THINKING, "Planning the next step")
        ScreenAgentState.WAITING_CONFIRMATION -> OrbPresentation(OrbVisualState.PROCESSING, "Waiting for your confirmation")
        ScreenAgentState.EXECUTING -> OrbPresentation(OrbVisualState.PROCESSING, "Executing a step")
        ScreenAgentState.VERIFYING -> OrbPresentation(OrbVisualState.ANALYZING, "Verifying the result")
        ScreenAgentState.PAUSED -> OrbPresentation(OrbVisualState.IDLE, "Screen agent paused")
        ScreenAgentState.BLOCKED -> OrbPresentation(OrbVisualState.VISION, "Blocked: protected screen")
        ScreenAgentState.ERROR -> OrbPresentation(OrbVisualState.ERROR, "Screen agent error")
    }
}
