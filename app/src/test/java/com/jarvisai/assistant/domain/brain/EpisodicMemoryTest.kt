package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class EpisodicMemoryTest {
    @Test fun records_and_lists_episodes() {
        val memory = InMemoryEpisodicMemory()
        memory.recordEpisode(Episode("e1", "First note", 1))
        memory.recordEpisode(Episode("e2", "Second note", 2))
        assertEquals(2, memory.listEpisodes().size)
    }

    @Test fun delete_removes_episode() {
        val memory = InMemoryEpisodicMemory()
        val id = memory.recordEpisode(Episode("e1", "First note", 1))
        assertTrue(memory.deleteEpisode(id))
        assertTrue(memory.listEpisodes().isEmpty())
    }
}
