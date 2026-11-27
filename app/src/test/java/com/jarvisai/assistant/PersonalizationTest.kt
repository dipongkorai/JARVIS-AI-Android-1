package com.jarvisai.assistant

import com.jarvisai.assistant.domain.PersonalizationDefaults
import com.jarvisai.assistant.domain.PersonalizationPrompt
import com.jarvisai.assistant.domain.PersonalizationReply
import com.jarvisai.assistant.domain.PersonalizationSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalizationTest {

    @Test
    fun defaultPreferredNameIsDipongkorAndEnabled() {
        val settings = PersonalizationSettings()
        assertEquals(PersonalizationDefaults.PREFERRED_NAME, settings.preferredName)
        assertTrue(settings.alwaysAddress)
    }

    @Test
    fun disabledOrBlankNameProducesNoInstruction() {
        assertNull(
            PersonalizationPrompt.systemInstruction(
                PersonalizationSettings(alwaysAddress = false),
                "en-US"
            )
        )
        assertNull(
            PersonalizationPrompt.systemInstruction(
                PersonalizationSettings(preferredName = "  "),
                "en-US"
            )
        )
    }

    @Test
    fun instructionCoversAllLanguagesAndAvoidsRepetition() {
        val instruction = PersonalizationPrompt.systemInstruction(PersonalizationSettings(), "en-US")
        assertTrue(instruction!!.contains("Dipongkor"))
        assertTrue(instruction.contains("English, Bengali, and Hindi"))
        assertTrue(instruction.contains("at most once per reply"))
        assertTrue(instruction.contains("spoken voice"))
    }

    @Test
    fun instructionUsesLocalScriptHintsForBengaliAndHindi() {
        assertTrue(
            PersonalizationPrompt.systemInstruction(PersonalizationSettings(), "bn-BD")!!
                .contains("দিপঙ্কর")
        )
        assertTrue(
            PersonalizationPrompt.systemInstruction(PersonalizationSettings(), "hi-IN")!!
                .contains("दिपोंकोर")
        )
    }

    @Test
    fun localReplyIsAddressedOnceWithLocalizedName() {
        val reply = PersonalizationReply.decorate("All systems ready.", PersonalizationSettings(), "bn-BD")
        assertTrue(reply.startsWith("দিপঙ্কর, "))
        assertEquals(1, reply.count { it == ',' })
    }

    @Test
    fun existingNameIsNotDuplicated() {
        val reply = PersonalizationReply.decorate(
            "Dipongkor, your notes are saved.",
            PersonalizationSettings(),
            "en-US"
        )
        assertEquals("Dipongkor, your notes are saved.", reply)
    }

    @Test
    fun disabledOrBlankNameLeavesReplyUnchanged() {
        val original = "All systems ready."
        assertFalse(
            PersonalizationReply.decorate(
                original,
                PersonalizationSettings(alwaysAddress = false),
                "en-US"
            ) != original
        )
        assertEquals(
            original,
            PersonalizationReply.decorate(
                original,
                PersonalizationSettings(preferredName = ""),
                "en-US"
            )
        )
    }
}
