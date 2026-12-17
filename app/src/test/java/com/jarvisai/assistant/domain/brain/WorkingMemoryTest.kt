package com.jarvisai.assistant.domain.brain

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkingMemoryTest {
    @Test fun keeps_only_capacity() {
        val memory = WorkingMemory(capacity = 2)
        memory.add("a")
        memory.add("b")
        memory.add("c")
        assertEquals(listOf("b", "c"), memory.snapshot())
    }

    @Test fun clear_empties() {
        val memory = WorkingMemory()
        memory.add("a")
        memory.clear()
        assertEquals(emptyList<String>(), memory.snapshot())
    }
}
