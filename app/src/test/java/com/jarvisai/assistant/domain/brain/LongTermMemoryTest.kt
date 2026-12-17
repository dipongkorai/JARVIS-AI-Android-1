package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class LongTermMemoryTest {
    @Test fun only_approved_facts_are_visible() {
        val memory = InMemoryLongTermMemory()
        memory.addFact(MemoryFact("1", "User prefers Bengali", "manual", 1))
        memory.addFact(MemoryFact("2", "User likes dark mode", "manual", 2, approved = true))
        val facts = memory.getApprovedFacts()
        assertEquals(1, facts.size)
        assertEquals("User likes dark mode", facts[0].text)
    }

    @Test fun delete_removes_fact() {
        val memory = InMemoryLongTermMemory()
        val id = memory.addFact(MemoryFact("1", "x", "s", 1, approved = true))
        assertTrue(memory.deleteFact(id))
        assertTrue(memory.getApprovedFacts().isEmpty())
    }
}
