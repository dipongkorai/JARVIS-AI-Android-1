package com.jarvisai.assistant.domain.brain

/**
 * S12.3 single source of truth for memory retrieval eligibility.
 *
 * Every retrieval path (cloud system prompt, Termux/offline knowledge items,
 * repository reads) must use the same rule: a fact is eligible only when it is
 * user-approved, enabled, and not past its expiry. Writing facts still goes
 * through MemoryEngine conflict/sensitive screening.
 */
object MemoryEligibility {

    fun isEligible(
        approved: Boolean,
        enabled: Boolean,
        expiresAt: Long?,
        nowMillis: Long
    ): Boolean = approved && enabled && (expiresAt == null || expiresAt > nowMillis)

    fun isActive(fact: MemoryFact, nowMillis: Long): Boolean =
        isEligible(fact.approved, fact.enabled, fact.expiresAt, nowMillis)

    fun filterActive(facts: Iterable<MemoryFact>, nowMillis: Long): List<MemoryFact> =
        facts.filter { isActive(it, nowMillis) }
}
