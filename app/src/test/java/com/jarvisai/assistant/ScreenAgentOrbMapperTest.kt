package com.jarvisai.assistant

import com.jarvisai.assistant.automation.ScreenAgentOrbMapper
import com.jarvisai.assistant.automation.ScreenAgentState
import com.jarvisai.assistant.ui.components.OrbVisualState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAgentOrbMapperTest {

    @Test
    fun everyStateMapsToAVisualAndNonBlankLabel() {
        ScreenAgentState.entries.forEach { state ->
            val presentation = ScreenAgentOrbMapper.map(state)
            assertTrue("No label for $state", presentation.label.isNotBlank())
        }
    }

    @Test
    fun keyStatesMapToHonestVisuals() {
        assertEquals(OrbVisualState.ERROR, ScreenAgentOrbMapper.map(ScreenAgentState.ERROR).visual)
        assertEquals(OrbVisualState.VISION, ScreenAgentOrbMapper.map(ScreenAgentState.OBSERVING).visual)
        assertEquals(OrbVisualState.THINKING, ScreenAgentOrbMapper.map(ScreenAgentState.PLANNING).visual)
        assertEquals(OrbVisualState.ANALYZING, ScreenAgentOrbMapper.map(ScreenAgentState.VERIFYING).visual)
        assertEquals(OrbVisualState.PROCESSING, ScreenAgentOrbMapper.map(ScreenAgentState.WAITING_CONFIRMATION).visual)
        assertEquals(OrbVisualState.IDLE, ScreenAgentOrbMapper.map(ScreenAgentState.PAUSED).visual)
    }

    @Test
    fun distinctStatesDoNotAllCollapseToIdle() {
        val visuals = ScreenAgentState.entries.map { ScreenAgentOrbMapper.map(it).visual }.distinct()
        assertTrue(visuals.size >= 5)
    }
}
