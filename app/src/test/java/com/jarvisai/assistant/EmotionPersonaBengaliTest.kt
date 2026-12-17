package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.BengaliIntelligence
import com.jarvisai.assistant.domain.cognitive.EmotionEngine
import com.jarvisai.assistant.domain.cognitive.EmotionSignal
import com.jarvisai.assistant.domain.cognitive.PersonaEngine
import com.jarvisai.assistant.domain.cognitive.ScriptBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionPersonaBengaliTest {

    // ---------- Emotion classification ----------

    @Test
    fun emotionDetectsEnglishSignals() {
        assertEquals(EmotionSignal.SAD, EmotionEngine.assess("I feel so sad today").signal)
        assertEquals(EmotionSignal.FRUSTRATED, EmotionEngine.assess("it is still broken, not working").signal)
        assertEquals(EmotionSignal.HAPPY, EmotionEngine.assess("thank you, that was awesome").signal)
        assertEquals(EmotionSignal.EXCITED, EmotionEngine.assess("amazing news, can't wait!").signal)
        assertEquals(EmotionSignal.URGENT, EmotionEngine.assess("please help asap, urgent").signal)
        assertEquals(EmotionSignal.JOKING, EmotionEngine.assess("haha that was funny").signal)
        assertEquals(EmotionSignal.NEUTRAL, EmotionEngine.assess("what time is it").signal)
    }

    @Test
    fun emotionDetectsBengaliSignals() {
        assertEquals(EmotionSignal.SAD, EmotionEngine.assess("আমার খুব মন খারাপ, কষ্ট হচ্ছে").signal)
        assertEquals(EmotionSignal.FRUSTRATED, EmotionEngine.assess("অ্যাপটা বারবার কাজ করছে না").signal)
        assertEquals(EmotionSignal.SAD, EmotionEngine.assess("আজ খুব দুঃখ লাগছে").signal)
        assertEquals(EmotionSignal.URGENT, EmotionEngine.assess("দ্রুত সাহায্য দরকার, জরুরি").signal)
    }

    @Test
    fun emotionNeverClaimsCertainty() {
        val assessment = EmotionEngine.assess("I am sad")
        assertTrue("confidence must stay below certainty", assessment.confidence < 1f)
        assertTrue(assessment.confidence > 0f)
        assertFalse(assessment.isNeutral)
    }

    @Test
    fun emotionIgnoresNegatedCues() {
        // "not happy" must not be classified as HAPPY
        val result = EmotionEngine.assess("I am not happy about this")
        assertFalse(result.signal == EmotionSignal.HAPPY)
    }

    @Test
    fun neutralTextProducesNoToneInstruction() {
        val neutral = EmotionEngine.assess("open the settings page")
        assertNull(EmotionEngine.toneInstruction(neutral, "en-US"))
        val sad = EmotionEngine.assess("I am sad")
        assertNotNull(EmotionEngine.toneInstruction(sad, "bn-BD"))
    }

    @Test
    fun voiceToneStaysWithinSafeTtsBounds() {
        EmotionSignal.values().forEach { signal ->
            val tone = EmotionEngine.voiceTone(signal)
            assertTrue("rate for $signal", tone.rateFactor in 0.8f..1.2f)
            assertTrue("pitch for $signal", tone.pitchFactor in 0.8f..1.2f)
        }
        assertEquals(1f, EmotionEngine.voiceTone(EmotionSignal.NEUTRAL).rateFactor, 0f)
    }

    // ---------- Bengali intelligence ----------

    @Test
    fun bengaliScriptDetectionIsAccurate() {
        assertEquals(ScriptBucket.BENGALI, BengaliIntelligence.scriptOf("আমি বাংলায় কথা বলি"))
        assertEquals(ScriptBucket.LATIN, BengaliIntelligence.scriptOf("hello there"))
        assertEquals(ScriptBucket.MIXED, BengaliIntelligence.scriptOf("আমি notes app খুলবো"))
        assertEquals(ScriptBucket.UNKNOWN, BengaliIntelligence.scriptOf("123 !!"))
        assertEquals(ScriptBucket.DEVANAGARI, BengaliIntelligence.scriptOf("मैं हिंदी बोलता हूँ"))
    }

    @Test
    fun mixedLanguageTurnsKeepBengaliPrimary() {
        // Bengali-dominant mixed turn: Bengali script wins, English term preserved.
        val signal = BengaliIntelligence.detect("আমি Termux চালাবো")
        assertTrue(signal.mixed)
        assertEquals("bn-BD", signal.primaryCode)
        assertTrue(signal.bengaliRatio > 0.2f)
        // Latin-dominant mixed turn honestly reports en-US as primary while still mixed.
        val latinDominant = BengaliIntelligence.detect("connect the Termux server আমি করবো")
        assertTrue(latinDominant.mixed)
        assertEquals("en-US", latinDominant.primaryCode)
    }

    @Test
    fun normalizationPreservesNamesAndTechnicalTerms() {
        val input = "  Termux  server\n connect   করবো  "
        assertEquals("Termux server connect করবো", BengaliIntelligence.normalize(input))
    }

    @Test
    fun bengaliQuestionAndPolitenessDetection() {
        assertTrue(BengaliIntelligence.isQuestion("তুমি কেমন আছো?"))
        assertTrue(BengaliIntelligence.isQuestion("এটা কীভাবে কাজ করে"))
        assertFalse(BengaliIntelligence.isQuestion("আজ আবহাওয়া ভালো"))
        assertEquals(BengaliIntelligence.Politeness.RESPECTFUL, BengaliIntelligence.politeness("আপনি কেমন আছেন?"))
        assertEquals(BengaliIntelligence.Politeness.INFORMAL, BengaliIntelligence.politeness("তুমি কী করছো"))
    }

    @Test
    fun bengaliReplyInstructionOnlyForBengaliTurns() {
        val bengali = BengaliIntelligence.detect("আমাকে সাহায্য করুন")
        assertTrue(BengaliIntelligence.replyInstruction(bengali).contains("Bengali"))
        val english = BengaliIntelligence.detect("please help me")
        assertEquals("", BengaliIntelligence.replyInstruction(english))
    }

    // ---------- Persona ----------

    @Test
    fun personaIsConsistentAcrossLanguages() {
        listOf("en-US", "bn-BD", "hi-IN").forEach { code ->
            val instruction = PersonaEngine.instruction(code)
            assertTrue(instruction.contains("JARVIS"))
            assertTrue(instruction.contains("never claim to be human"))
        }
        assertTrue(PersonaEngine.instruction("bn-BD").contains("Bengali"))
        assertTrue(PersonaEngine.instruction("hi-IN").contains("Hindi"))
    }

    @Test
    fun turnInstructionCombinesPersonaEmotionAndLanguage() {
        val combined = PersonaEngine.turnInstruction("আমার খুব কষ্ট হচ্ছে, সাহায্য করুন", "bn-BD")
        assertTrue(combined.contains("JARVIS"))
        assertTrue(combined.contains("Emotional context"))
        assertTrue(combined.contains("Bengali"))
    }

    @Test
    fun offlineReplyShapingOnlyWhenSignalIsStrong() {
        val sad = EmotionEngine.assess("I am very sad and lonely")
        assertTrue(sad.isStrong)
        val shaped = PersonaEngine.shapeOfflineReply("Here is your note.", sad, "en-US")
        assertTrue(shaped.contains("I'm here with you."))
        assertTrue(shaped.endsWith("Here is your note."))

        val neutral = EmotionEngine.assess("show my notes")
        assertEquals("Here is your note.", PersonaEngine.shapeOfflineReply("Here is your note.", neutral, "en-US"))
    }

    @Test
    fun offlineReplyShapingUsesBengaliWhenRequested() {
        val sad = EmotionEngine.assess("আমার খুব কষ্ট হচ্ছে, একা লাগছে")
        assertTrue(sad.isStrong)
        val shaped = PersonaEngine.shapeOfflineReply("নোটটি এখানে।", sad, "bn-BD")
        assertTrue(shaped.contains("পাশে আছি"))
    }
}
