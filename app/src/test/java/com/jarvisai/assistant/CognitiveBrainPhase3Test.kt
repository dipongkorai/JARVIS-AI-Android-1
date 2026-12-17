package com.jarvisai.assistant

import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.brain.MemoryFact
import com.jarvisai.assistant.domain.brain.MemoryQuery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CognitiveBrainPhase3Test {
    @Test fun exposes_phase3_memory_engines() {
        val brain = CognitiveBrain()
        val candidate = brain.memoryInferenceEngine.inferCandidates("My name is Dipongkor", 10).single()
        assertEquals("Name", candidate.key)
        assertEquals("Dipongkor", candidate.value)

        brain.longTermMemory.addFact(MemoryFact("1", "Name: Dipongkor", "manual", 20, approved = true))
        val found = brain.memoryRetrieval.rank(
            brain.longTermMemory.getApprovedFacts(),
            MemoryQuery(text = "Dipongkor"),
            30
        )
        assertEquals("1", found.single().id)

        assertEquals(30L + 7L * 24 * 60 * 60 * 1000, brain.memoryRetention.expiryFor(30, 7))
        assertTrue(brain.memoryExport.toJson(brain.longTermMemory.getApprovedFacts()).contains("Dipongkor"))
    }
}
