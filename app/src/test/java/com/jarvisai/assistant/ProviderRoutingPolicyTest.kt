package com.jarvisai.assistant

import com.jarvisai.assistant.domain.provider.ProviderAvailability
import com.jarvisai.assistant.domain.provider.ProviderFailureClassifier
import com.jarvisai.assistant.domain.provider.ProviderFailureKind
import com.jarvisai.assistant.domain.provider.ProviderHealthMonitor
import com.jarvisai.assistant.domain.provider.ProviderHealthState
import com.jarvisai.assistant.domain.provider.ProviderHealthStatus
import com.jarvisai.assistant.domain.provider.ProviderRoutingPolicy
import com.jarvisai.assistant.domain.provider.StreamTimeoutPolicy
import com.jarvisai.assistant.data.preferences.ProviderFailoverPolicy
import com.jarvisai.assistant.network.EndpointSecurity
import com.jarvisai.assistant.providers.AiProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRoutingPolicyTest {

    private fun available(
        provider: AiProviderType,
        credential: Boolean = true,
        endpointAllowed: Boolean = true,
        loopback: Boolean = provider == AiProviderType.TERMUX_LOCAL,
        discovery: Boolean = false
    ) = ProviderAvailability(provider, credential, endpointAllowed, loopback, discovery)

    @Test
    fun classifiesProviderFailuresSeparately() {
        assertEquals(ProviderFailureKind.AUTHENTICATION, ProviderFailureClassifier.classify("Authentication failed (HTTP 401): Check your API key", 401))
        assertEquals(ProviderFailureKind.AUTHENTICATION, ProviderFailureClassifier.classify("forbidden", 403))
        assertEquals(ProviderFailureKind.RATE_LIMIT, ProviderFailureClassifier.classify("Rate limit exceeded (HTTP 429)", 429))
        assertEquals(ProviderFailureKind.SERVER_ERROR, ProviderFailureClassifier.classify("HTTP 503: unavailable", 503))
        assertEquals(ProviderFailureKind.TIMEOUT, ProviderFailureClassifier.classify("Stream timed out before the first token"))
        assertEquals(ProviderFailureKind.TIMEOUT, ProviderFailureClassifier.classify("Request timeout", 408))
        assertEquals(ProviderFailureKind.CONNECTION, ProviderFailureClassifier.classify("Connection refused"))
        assertEquals(ProviderFailureKind.INVALID_REQUEST, ProviderFailureClassifier.classify("bad request", 400))
        assertEquals(ProviderFailureKind.CONFIGURATION, ProviderFailureClassifier.classify("Cleartext HTTP is only allowed for localhost (127.0.0.1)."))
        assertEquals(ProviderFailureKind.CONFIGURATION, ProviderFailureClassifier.classify("model not found"))
        assertEquals(ProviderFailureKind.CANCELLED, ProviderFailureClassifier.classify("Generation cancelled by user"))
        assertEquals(ProviderFailureKind.CANCELLED, ProviderFailureClassifier.classify("Request canceled"))
    }

    @Test
    fun cancellationIsNeverRetryableOrCountedAsFailure() {
        assertFalse(ProviderFailureClassifier.allowsFailover(ProviderFailureKind.CANCELLED))
        assertFalse(ProviderFailureClassifier.isRetryable(ProviderFailureKind.CANCELLED))
        val initial = ProviderHealthState()
        val afterCancel = initial.recordFailure(ProviderFailureKind.CANCELLED, nowMillis = 1000L, message = "cancelled")
        assertEquals(initial, afterCancel)

        val monitor = ProviderHealthMonitor(clock = { 5000L })
        monitor.recordFailure(AiProviderType.OPENAI, ProviderFailureKind.CANCELLED, "cancelled")
        assertEquals(ProviderHealthStatus.UNKNOWN, monitor.stateFor(AiProviderType.OPENAI).status)
        assertEquals(0, monitor.stateFor(AiProviderType.OPENAI).consecutiveFailures)
    }

    @Test
    fun cooldownIsBoundedAndRecoversAfterExpiry() {
        assertEquals(5_000L, ProviderHealthState.cooldownMillisFor(1))
        assertEquals(10_000L, ProviderHealthState.cooldownMillisFor(2))
        assertEquals(300_000L, ProviderHealthState.cooldownMillisFor(20))
        val failed = ProviderHealthState().recordFailure(ProviderFailureKind.SERVER_ERROR, 1000L, "HTTP 500")
        assertTrue(failed.isCoolingDown(2000L))
        assertFalse(failed.isCoolingDown(1000L + 5_000L))
        val recovered = failed.recordSuccess(9000L, 250L)
        assertEquals(ProviderHealthStatus.HEALTHY, recovered.status)
        assertEquals(0, recovered.cooldownUntilMillis)
        assertEquals(0, recovered.consecutiveFailures)
    }

    @Test
    fun healthMonitorTracksAndResetsProviders() {
        val monitor = ProviderHealthMonitor(clock = { 1000L })
        monitor.recordSuccess(AiProviderType.GROQ, latencyMs = 120L)
        assertEquals(ProviderHealthStatus.HEALTHY, monitor.stateFor(AiProviderType.GROQ).status)
        monitor.recordFailure(AiProviderType.GROQ, ProviderFailureKind.RATE_LIMIT, "HTTP 429")
        assertEquals(ProviderHealthStatus.COOLING_DOWN, monitor.stateFor(AiProviderType.GROQ).status)
        assertTrue(monitor.stateFor(AiProviderType.GROQ).isCoolingDown(2000L))
        assertTrue(monitor.statesFlow.value.containsKey(AiProviderType.GROQ))
        monitor.reset()
        assertEquals(ProviderHealthStatus.UNKNOWN, monitor.stateFor(AiProviderType.GROQ).status)
        assertTrue(monitor.snapshot().isEmpty())
    }

    @Test
    fun activeProviderComesFirstThenConfiguredProvidersInStableOrder() {
        val decision = ProviderRoutingPolicy.decide(
            availability = AiProviderType.entries.map { available(it) },
            activeProvider = AiProviderType.DEEPSEEK,
            internetAvailable = true,
            failoverPolicy = ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER
        )
        assertEquals(AiProviderType.DEEPSEEK, decision.orderedRoutes.first().provider)
        val rest = decision.orderedRoutes.drop(1).map { it.provider }
        assertEquals(rest.sortedBy { it.ordinal }, rest)
        assertEquals(AiProviderType.entries.size, decision.orderedRoutes.map { it.provider }.distinct().size)
    }

    @Test
    fun uncredentialedEndpointRejectedAndCoolingProvidersAreSkipped() {
        val failing = mapOf(
            AiProviderType.OPENAI to ProviderHealthState().recordFailure(ProviderFailureKind.SERVER_ERROR, 1000L)
        )
        val decision = ProviderRoutingPolicy.decide(
            availability = listOf(
                available(AiProviderType.OPENAI),
                available(AiProviderType.GROQ, credential = false),
                available(AiProviderType.MISTRAL, endpointAllowed = false),
                available(AiProviderType.DEEPSEEK)
            ),
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = true,
            health = failing,
            nowMillis = 2000L,
            failoverPolicy = ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER
        )
        assertEquals(listOf(AiProviderType.DEEPSEEK), decision.orderedRoutes.map { it.provider })
        assertTrue(decision.skippedReasons[AiProviderType.OPENAI]!!.contains("Cooling down"))
        assertTrue(decision.skippedReasons[AiProviderType.GROQ]!!.contains("credential"))
        assertTrue(decision.skippedReasons[AiProviderType.MISTRAL]!!.contains("Endpoint"))
    }

    @Test
    fun termuxLoopbackIsEligibleWithoutInternetButCloudIsNot() {
        val availability = listOf(
            available(AiProviderType.OPENAI),
            available(AiProviderType.TERMUX_LOCAL, credential = true, loopback = true, discovery = true),
            available(AiProviderType.GROQ)
        )
        val offlineDecision = ProviderRoutingPolicy.decide(
            availability = availability,
            activeProvider = AiProviderType.OPENAI,
            internetAvailable = false,
            failoverPolicy = ProviderFailoverPolicy.CONSENTED_CLOUD_FAILOVER
        )
        assertEquals(listOf(AiProviderType.TERMUX_LOCAL), offlineDecision.orderedRoutes.map { it.provider })
        assertTrue(offlineDecision.orderedRoutes.single().localLoopback)
        assertTrue(offlineDecision.orderedRoutes.single().needsModelDiscovery)
        assertTrue(offlineDecision.skippedReasons[AiProviderType.OPENAI]!!.contains("internet"))

        val nonLoopbackTermux = ProviderRoutingPolicy.decide(
            availability = listOf(available(AiProviderType.TERMUX_LOCAL, loopback = false)),
            activeProvider = AiProviderType.TERMUX_LOCAL,
            internetAvailable = false
        )
        assertFalse(nonLoopbackTermux.hasEligibleRoute)
    }

    @Test
    fun endpointSecurityAllowsHttpsAndLoopbackCleartextButRejectsRemoteCleartext() {
        assertTrue(EndpointSecurity.isValidEndpoint("https://api.openai.com/v1"))
        assertTrue(EndpointSecurity.isValidEndpoint("http://127.0.0.1:3001/v1"))
        assertTrue(EndpointSecurity.isValidEndpoint("http://localhost:3001/v1"))
        assertFalse(EndpointSecurity.isValidEndpoint("http://api.example.com/v1"))
        assertTrue(EndpointSecurity.isLoopbackEndpoint("http://127.0.0.1:3001/v1"))
        assertFalse(EndpointSecurity.isLoopbackEndpoint("https://api.openai.com/v1"))
        assertFalse(EndpointSecurity.isLoopbackEndpoint("not a url"))
    }

    @Test
    fun streamTimeoutPolicyBoundsFirstTokenAndIdleDistinctly() {
        val start = 1_000_000_000L
        val deadline = StreamTimeoutPolicy.deadlineNanos(start, StreamTimeoutPolicy.DEFAULT_FIRST_TOKEN_TIMEOUT_MS)
        assertFalse(StreamTimeoutPolicy.hasExpired(deadline, start))
        assertTrue(StreamTimeoutPolicy.hasExpired(deadline, deadline))
        assertEquals(100L, StreamTimeoutPolicy.nextPollMillis(deadline, start))
        assertEquals(5L, StreamTimeoutPolicy.nextPollMillis(start + 5_000_000L, start))
        assertTrue(StreamTimeoutPolicy.nextPollMillis(deadline, deadline + 1L) >= 1L)
        assertEquals(StreamTimeoutPolicy.MESSAGE_FIRST_TOKEN_TIMEOUT, StreamTimeoutPolicy.failureMessage(gotFirstToken = false))
        assertEquals(StreamTimeoutPolicy.MESSAGE_IDLE_TIMEOUT, StreamTimeoutPolicy.failureMessage(gotFirstToken = true))
        assertEquals(ProviderFailureKind.TIMEOUT, StreamTimeoutPolicy.failureKind())
        assertTrue(StreamTimeoutPolicy.failureMessage(true).contains("idle", ignoreCase = true))
    }
}
