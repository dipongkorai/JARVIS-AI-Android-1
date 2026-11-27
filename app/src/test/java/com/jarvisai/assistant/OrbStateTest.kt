package com.jarvisai.assistant

import com.jarvisai.assistant.ui.components.OrbStateBus
import com.jarvisai.assistant.ui.components.OrbVisualState
import org.junit.Assert.assertEquals
import org.junit.Test

class OrbStateTest {

    @Test
    fun allSixVisualStatesAreRepresentable() {
        OrbVisualState.entries.forEach { state ->
            OrbStateBus.setState(state)
            assertEquals(state, OrbStateBus.state.value)
        }
    }

    @Test
    fun waveformIsClampedToZeroToOne() {
        OrbStateBus.setWaveform(3f)
        assertEquals(1f, OrbStateBus.waveform.value, 0.0001f)
        OrbStateBus.setWaveform(-2f)
        assertEquals(0f, OrbStateBus.waveform.value, 0.0001f)
    }

    @Test
    fun nonActiveStatesClearTheWaveform() {
        OrbStateBus.setWaveform(0.7f)
        OrbStateBus.setState(OrbVisualState.STOPPED)
        assertEquals(0f, OrbStateBus.waveform.value, 0.0001f)
    }
}
