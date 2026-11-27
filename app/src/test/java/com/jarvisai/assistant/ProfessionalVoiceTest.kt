package com.jarvisai.assistant

import com.jarvisai.assistant.domain.ProfessionalVoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfessionalVoiceTest {

    @Test
    fun instructionOnlyAppliesToEnabledBengali() {
        val instruction = ProfessionalVoice.systemInstruction(true, "bn-BD")
        assertTrue(instruction != null)
        assertTrue(instruction!!.contains(" professional Bengali", ignoreCase = true))
        assertTrue(instruction.contains("আপনি"))

        assertNull(ProfessionalVoice.systemInstruction(false, "bn-BD"))
        assertNull(ProfessionalVoice.systemInstruction(true, "en-US"))
        assertNull(ProfessionalVoice.systemInstruction(true, "hi-IN"))
    }

    @Test
    fun cadenceKeepsBaseValuesOutsideBengali() {
        val english = ProfessionalVoice.cadence(true, "en-US", 1.1f, 1.2f)
        assertEquals(1.1f, english.rate)
        assertEquals(1.2f, english.pitch)
    }

    @Test
    fun cadenceSoftensBengaliWithoutIgnoringUserSliders() {
        val bengali = ProfessionalVoice.cadence(true, "bn-BD", 1.0f, 1.0f)
        assertTrue(bengali.rate < 1.0f)
        assertTrue(bengali.pitch < 1.0f)
        assertTrue(bengali.rate >= 0.6f)

        val disabled = ProfessionalVoice.cadence(false, "bn-BD", 1.0f, 1.0f)
        assertEquals(1.0f, disabled.rate)
        assertEquals(1.0f, disabled.pitch)
    }
}
