package com.jarvisai.assistant.domain.brain

/** A user-approved long-term memory fact. */
data class MemoryFact(
    val id: String,
    val text: String,
    val source: String,
    val timestamp: Long,
    val approved: Boolean = false
)

interface LongTermMemory {
    fun addFact(fact: MemoryFact): String
    fun getApprovedFacts(): List<MemoryFact>
    fun deleteFact(id: String): Boolean
}

/** In-memory implementation used until the existing Room store is integrated. */
class InMemoryLongTermMemory : LongTermMemory {
    private val facts = LinkedHashMap<String, MemoryFact>()

    override fun addFact(fact: MemoryFact): String {
        val id = fact.id
        facts[id] = fact
        return id
    }

    override fun getApprovedFacts(): List<MemoryFact> =
        facts.values.filter { it.approved }.sortedBy { it.timestamp }

    override fun deleteFact(id: String): Boolean = facts.remove(id) != null
}
