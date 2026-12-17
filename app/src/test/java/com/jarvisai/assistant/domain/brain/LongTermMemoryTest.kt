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

    @Test fun active_facts_exclude_disabled_unapproved_and_expired() {
        val memory = InMemoryLongTermMemory()
        val now = 10_000L
        memory.addFact(MemoryFact("disabled", "User likes tea", "manual", 1, approved = true, enabled = false))
        memory.addFact(MemoryFact("unapproved", "User likes juice", "manual", 2, approved = false))
        memory.addFact(MemoryFact("expired", "User likes coffee", "manual", 3, approved = true, expiresAt = now))
        memory.addFact(MemoryFact("active", "User likes milk", "manual", 4, approved = true, expiresAt = now + 1))
        val active = memory.getActiveApprovedFacts(now)
        assertEquals(listOf("active"), active.map { it.id })
    }

    @Test fun search_ranks_keywords_project_and_recency() {
        val day = 24L * 60 * 60 * 1000
        val now = 1_000_000_000_000L
        val memory = InMemoryLongTermMemory()
        memory.addFact(
            MemoryFact(
                "old",
                "User prefers Bengali replies",
                "manual",
                now - 90 * day,
                approved = true
            )
        )
        memory.addFact(
            MemoryFact(
                "keyword",
                "User likes dark mode",
                "manual",
                now - 60 * day,
                approved = true,
                project = "other"
            )
        )
        memory.addFact(
            MemoryFact(
                "project",
                "User likes classical music",
                "manual",
                now - 60 * day,
                approved = true,
                project = "home"
            )
        )

        assertEquals("keyword", memory.search(MemoryQuery(text = "dark mode", limit = 3), now).first().id)
        assertEquals("project", memory.search(MemoryQuery(project = "home", limit = 3), now).first().id)

        val byRecency = memory.search(MemoryQuery(limit = 3), now)
        assertEquals("keyword", byRecency.first().id)
        assertEquals("old", byRecency.last().id)

        assertEquals(1, memory.search(MemoryQuery(limit = 1), now).size)
        assertTrue(memory.search(MemoryQuery(limit = 0), now).isEmpty())
    }

    @Test fun search_excludes_disabled_and_expired_facts() {
        val memory = InMemoryLongTermMemory()
        val now = 500L
        memory.addFact(MemoryFact("disabled", "dark mode", "manual", 1, approved = true, enabled = false))
        memory.addFact(MemoryFact("expired", "dark mode", "manual", 2, approved = true, expiresAt = now - 1))
        memory.addFact(MemoryFact("active", "dark mode", "manual", 3, approved = true, expiresAt = now + 100))
        assertEquals(listOf("active"), memory.search(MemoryQuery(text = "dark mode"), now).map { it.id })
    }

    @Test fun update_approval_enable_clear_controls() {
        val memory = InMemoryLongTermMemory()
        memory.addFact(MemoryFact("1", "User likes tea", "manual", 1))

        assertTrue(memory.setApproval("1", true))
        assertTrue(memory.updateFact(MemoryFact("1", "User likes green tea", "manual", 2, approved = true)))
        assertEquals("User likes green tea", memory.getApprovedFacts().single().text)

        assertTrue(memory.setEnabled("1", false))
        assertTrue(memory.getActiveApprovedFacts(10).isEmpty())

        assertTrue(memory.clear())
        assertTrue(memory.getApprovedFacts().isEmpty())
        assertFalse(memory.setApproval("missing", true))
        assertFalse(memory.updateFact(MemoryFact("missing", "x", "s", 1, approved = true)))
    }

    @Test fun forget_expired_removes_only_expired_facts() {
        val memory = InMemoryLongTermMemory()
        memory.addFact(MemoryFact("1", "expired", "manual", 1, approved = true, expiresAt = 100))
        memory.addFact(MemoryFact("2", "kept", "manual", 2, approved = true, expiresAt = 300))
        memory.addFact(MemoryFact("3", "forever", "manual", 3, approved = true))
        assertEquals(1, memory.forgetExpired(200))
        assertEquals(listOf("2", "3"), memory.getApprovedFacts().map { it.id })
    }

    @Test fun retention_policy_computes_expiry() {
        val now = 1_000L
        val sevenDays = 7L * 24 * 60 * 60 * 1000
        assertEquals(now + sevenDays, MemoryRetention.expiryFor(now, 7))
        assertNull(MemoryRetention.expiryFor(now, 0))
        assertTrue(
            MemoryRetention.isExpired(
                MemoryFact("1", "x", "s", 1, approved = true, expiresAt = now),
                now
            )
        )
        assertFalse(
            MemoryRetention.isExpired(
                MemoryFact("1", "x", "s", 1, approved = true, expiresAt = now + 1),
                now
            )
        )
    }

    @Test fun export_json_contains_fields_and_escapes() {
        val memory = InMemoryLongTermMemory()
        memory.addFact(
            MemoryFact(
                id = "1",
                text = "User said \"hello\"\nline",
                source = "manual",
                timestamp = 42,
                approved = true,
                project = "proj",
                keywords = listOf("hello"),
                expiresAt = 99
            )
        )
        val json = memory.exportJson()
        assertTrue(json.contains("\"text\":\"User said \\\"hello\\\"\\nline\""))
        assertTrue(json.contains("\"project\":\"proj\""))
        assertTrue(json.contains("\"expiresAt\":99"))
        assertTrue(json.contains("\"keywords\":[\"hello\"]"))
        assertTrue(json.contains("\"approved\":true"))
    }
}
