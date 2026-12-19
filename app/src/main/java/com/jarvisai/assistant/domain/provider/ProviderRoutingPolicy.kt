package com.jarvisai.assistant.domain.provider

import com.jarvisai.assistant.providers.AiProviderType

/**
 * Input describing whether one provider is actually usable in this process.
 * This is derived from stored configuration and measured endpoint security;
 * never from hardcoded capability claims.
 */
data class ProviderAvailability(
    val provider: AiProviderType,
    val hasCredential: Boolean,
    val endpointAllowed: Boolean,
    val loopbackEndpoint: Boolean = false,
    val modelDiscoveryPending: Boolean = false
)

data class ProviderRoute(
    val provider: AiProviderType,
    val localLoopback: Boolean,
    val needsModelDiscovery: Boolean
)

data class ProviderRoutingDecision(
    val orderedRoutes: List<ProviderRoute>,
    val skippedReasons: Map<AiProviderType, String> = emptyMap()
) {
    val hasEligibleRoute: Boolean get() = orderedRoutes.isNotEmpty()
}

/**
 * Pure provider routing policy.
 *
 * Rules:
 *  - the user's selected active provider is offered first;
 *  - other providers follow in stable enum order only when explicitly configured
 *    (stored credential + allowed endpoint);
 *  - a loopback Termux endpoint is local and remains eligible without validated
 *    internet; remote/cloud providers require validated internet;
 *  - a cooling-down provider is skipped until its bounded cooldown expires;
 *  - every provider appears at most once. Callers enforce a single attempt per
 *    provider per turn and never fail over after the first token.
 */
object ProviderRoutingPolicy {

    fun decide(
        availability: List<ProviderAvailability>,
        activeProvider: AiProviderType,
        internetAvailable: Boolean,
        health: Map<AiProviderType, ProviderHealthState> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): ProviderRoutingDecision {
        val orderedInputs = availability.sortedWith(
            compareBy<ProviderAvailability> { it.provider != activeProvider }
                .thenBy { it.provider.ordinal }
        )
        val routes = mutableListOf<ProviderRoute>()
        val skipped = linkedMapOf<AiProviderType, String>()
        for (item in orderedInputs) {
            if (!item.endpointAllowed) {
                skipped[item.provider] = "Endpoint rejected by security policy"
                continue
            }
            if (!item.hasCredential) {
                skipped[item.provider] = "No credential configured"
                continue
            }
            val localLoopback = item.provider == AiProviderType.TERMUX_LOCAL && item.loopbackEndpoint
            if (!internetAvailable && !localLoopback) {
                skipped[item.provider] = "No validated internet"
                continue
            }
            val state = health[item.provider] ?: ProviderHealthState()
            if (state.isCoolingDown(nowMillis)) {
                skipped[item.provider] = "Cooling down after ${state.lastFailureKind?.name?.lowercase() ?: "failure"}"
                continue
            }
            routes += ProviderRoute(
                provider = item.provider,
                localLoopback = localLoopback,
                needsModelDiscovery = item.modelDiscoveryPending
            )
        }
        return ProviderRoutingDecision(orderedRoutes = routes, skippedReasons = skipped)
    }

    fun hasEligibleRoute(
        availability: List<ProviderAvailability>,
        activeProvider: AiProviderType,
        internetAvailable: Boolean,
        health: Map<AiProviderType, ProviderHealthState> = emptyMap(),
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = decide(availability, activeProvider, internetAvailable, health, nowMillis).hasEligibleRoute

    /** Short safe summary for diagnostics; contains no credentials. */
    fun describe(decision: ProviderRoutingDecision): String =
        if (decision.orderedRoutes.isEmpty()) {
            "Offline local rules only"
        } else {
            decision.orderedRoutes.joinToString(" → ") { route ->
                route.provider.displayName + if (route.needsModelDiscovery) " (discover models)" else ""
            }
        }
}
