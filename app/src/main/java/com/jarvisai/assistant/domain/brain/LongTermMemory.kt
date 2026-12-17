package com.jarvisai.assistant.domain.brain

/**
 * A typed long-term memory fact.
 *
 * Additional Phase 3 fields are defaulted so existing call sites stay backward compatible.
 * Only approved, enabled and non-expired facts are eligible for retrieval.
 */
data class MemoryFact(
    val id: String,
    val text: String,
    val source: String,
    val timestamp: Long,
    val approved: Boolean = false,
    val confidence: Double = 1.0,
    val expiresAt: Long? = null,
    val project: String = "",
    val keywords: List<String> = emptyList(),
    val enabled: Boolean = true
)

/** Retrieval request. `text` is tokenized into keywords automatically. */
data class MemoryQuery(
    val text: String = "",
    val keywords: List<String> = emptyList(),
    val project: String? = null,
    val limit: Int = 10
)

/** Deterministic, pure-Kotlin ranking over memory facts. */
object MemoryRetrieval {
    private const val RECENCY_WINDOW_MS = 30L * 24 * 60 * 60 * 1000

    fun keywords(text: String): List<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{M}\\p{N}]+"))
            .filter { it.length >= 2 }
            .distinct()

    /** A fact is active only when approved, enabled and not past its expiry. */
    fun isActive(fact: MemoryFact, now: Long): Boolean =
        fact.approved && fact.enabled && (fact.expiresAt == null || fact.expiresAt > now)

    fun rank(facts: List<MemoryFact>, query: MemoryQuery, now: Long): List<MemoryFact> {
        if (query.limit <= 0) return emptyList()
        val queryKeywords = (query.keywords + keywords(query.text))
            .map { it.lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
        val active = facts.filter { isActive(it, now) }
        return active
            .map { fact -> fact to score(fact, queryKeywords, query.project, now) }
            .sortedWith(
                compareByDescending<Pair<MemoryFact, Double>> { it.second }
                    .thenByDescending { it.first.timestamp }
                    .thenBy { it.first.id }
            )
            .map { it.first }
            .take(query.limit)
    }

    fun score(fact: MemoryFact, queryKeywords: List<String>, project: String?, now: Long): Double {
        val factKeywords = (fact.keywords + keywords(fact.text) + keywords(fact.project))
            .map { it.lowercase() }
            .toSet()
        val overlap = if (queryKeywords.isEmpty()) {
            0.0
        } else {
            queryKeywords.count { it in factKeywords }.toDouble() / queryKeywords.size
        }
        val projectBoost = if (!project.isNullOrBlank() && fact.project.equals(project, ignoreCase = true)) {
            0.5
        } else {
            0.0
        }
        val ageMs = (now - fact.timestamp).coerceAtLeast(0L)
        val recency = 1.0 / (1.0 + ageMs.toDouble() / RECENCY_WINDOW_MS)
        val confidence = fact.confidence.coerceIn(0.0, 1.0)
        return overlap * 1.0 + projectBoost + recency * 0.5 + confidence * 0.25
    }
}

/** Retention controls: 0 days means keep until the user deletes the fact. */
object MemoryRetention {
    const val KEEP_FOREVER_DAYS = 0
    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun expiryFor(now: Long, retentionDays: Int): Long? =
        if (retentionDays <= KEEP_FOREVER_DAYS) null else now + retentionDays.toLong() * DAY_MS

    fun isExpired(fact: MemoryFact, now: Long): Boolean =
        fact.expiresAt != null && fact.expiresAt <= now
}

/** User-initiated JSON export of memory facts (pure Kotlin, no Android dependencies). */
object MemoryExport {
    fun toJson(facts: List<MemoryFact>): String {
        val out = StringBuilder()
        out.append('[')
        facts.forEachIndexed { index, fact ->
            if (index > 0) out.append(',')
            out.append('{')
            out.append("\"id\":\"").append(escape(fact.id)).append("\",")
            out.append("\"text\":\"").append(escape(fact.text)).append("\",")
            out.append("\"source\":\"").append(escape(fact.source)).append("\",")
            out.append("\"timestamp\":").append(fact.timestamp).append(',')
            out.append("\"approved\":").append(fact.approved).append(',')
            out.append("\"enabled\":").append(fact.enabled).append(',')
            out.append("\"confidence\":").append(fact.confidence).append(',')
            out.append("\"project\":\"").append(escape(fact.project)).append("\",")
            out.append("\"expiresAt\":").append(fact.expiresAt?.toString() ?: "null").append(',')
            out.append("\"keywords\":[")
            fact.keywords.forEachIndexed { i, keyword ->
                if (i > 0) out.append(',')
                out.append('"').append(escape(keyword)).append('"')
            }
            out.append("]}")
        }
        out.append(']')
        return out.toString()
    }

    private fun escape(value: String): String = buildString {
        for (ch in value) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }
}

interface LongTermMemory {
    fun addFact(fact: MemoryFact): String
    fun getApprovedFacts(): List<MemoryFact>
    fun deleteFact(id: String): Boolean

    fun updateFact(fact: MemoryFact): Boolean = false
    fun setApproval(id: String, approved: Boolean): Boolean = false
    fun setEnabled(id: String, enabled: Boolean): Boolean = false
    fun clear(): Boolean = false

    /** Approved, enabled and non-expired facts ordered by timestamp. */
    fun getActiveApprovedFacts(now: Long): List<MemoryFact> =
        getApprovedFacts().filter { MemoryRetrieval.isActive(it, now) }

    /** Ranked retrieval over active facts (recency, project, keywords, confidence). */
    fun search(query: MemoryQuery, now: Long): List<MemoryFact> =
        MemoryRetrieval.rank(getApprovedFacts(), query, now)

    /** Removes expired facts; returns how many were removed. */
    fun forgetExpired(now: Long): Int = 0

    fun exportJson(): String = MemoryExport.toJson(getApprovedFacts())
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

    override fun updateFact(fact: MemoryFact): Boolean {
        if (fact.id !in facts) return false
        facts[fact.id] = fact
        return true
    }

    override fun setApproval(id: String, approved: Boolean): Boolean {
        val existing = facts[id] ?: return false
        facts[id] = existing.copy(approved = approved)
        return true
    }

    override fun setEnabled(id: String, enabled: Boolean): Boolean {
        val existing = facts[id] ?: return false
        facts[id] = existing.copy(enabled = enabled)
        return true
    }

    override fun clear(): Boolean {
        facts.clear()
        return true
    }

    override fun getActiveApprovedFacts(now: Long): List<MemoryFact> =
        facts.values
            .filter { MemoryRetrieval.isActive(it, now) }
            .sortedBy { it.timestamp }

    override fun search(query: MemoryQuery, now: Long): List<MemoryFact> =
        MemoryRetrieval.rank(facts.values.toList(), query, now)

    override fun forgetExpired(now: Long): Int {
        val expiredIds = facts.values
            .filter { it.expiresAt != null && it.expiresAt <= now }
            .map { it.id }
        expiredIds.forEach { facts.remove(it) }
        return expiredIds.size
    }

    override fun exportJson(): String = MemoryExport.toJson(facts.values.toList())
}
