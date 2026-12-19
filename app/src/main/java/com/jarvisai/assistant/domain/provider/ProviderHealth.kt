package com.jarvisai.assistant.domain.provider

import com.jarvisai.assistant.providers.AiProviderType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Provider failures are classified separately so routing and health can make
 * honest decisions. A user cancellation is never a provider failure.
 */
enum class ProviderFailureKind {
    AUTHENTICATION,
    RATE_LIMIT,
    SERVER_ERROR,
    TIMEOUT,
    CONNECTION,
    INVALID_REQUEST,
    CONFIGURATION,
    CANCELLED,
    UNKNOWN
}

object ProviderFailureClassifier {

    /**
     * Maps a real client error message (and optional HTTP code) to a stable
     * failure kind. No prompt, token or credential is ever part of the result.
     */
    fun classify(message: String?, httpCode: Int? = null): ProviderFailureKind {
        if (httpCode != null) {
            when {
                httpCode == 401 || httpCode == 403 -> return ProviderFailureKind.AUTHENTICATION
                httpCode == 408 -> return ProviderFailureKind.TIMEOUT
                httpCode == 429 -> return ProviderFailureKind.RATE_LIMIT
                httpCode == 400 || httpCode == 422 -> return ProviderFailureKind.INVALID_REQUEST
                httpCode in 500..599 -> return ProviderFailureKind.SERVER_ERROR
            }
        }
        val m = message?.lowercase().orEmpty()
        if (m.isBlank()) return ProviderFailureKind.UNKNOWN
        return when {
            m.contains("cancelled") || m.contains("canceled") || m.contains("cancellation") ->
                ProviderFailureKind.CANCELLED
            m.contains("authentication failed") || m.contains("http 401") || m.contains("http 403") ||
                m.contains("unauthorized") || m.contains("invalid api key") ||
                m.contains("missing api key") || m.contains("api key not configured") ||
                m.contains("no api key") ||
                m.contains("check your api key") -> ProviderFailureKind.AUTHENTICATION
            m.contains("http 408") || m.contains("request timeout") ->
                ProviderFailureKind.TIMEOUT
            m.contains("rate limit") || m.contains("too many requests") ||
                m.contains("http 429") -> ProviderFailureKind.RATE_LIMIT
            m.contains("timed out") || m.contains("timeout") || m.contains("time out") ->
                ProviderFailureKind.TIMEOUT
            m.contains("http 400") || m.contains("http 422") || m.contains("invalid request") ||
                m.contains("bad request") || m.contains("malformed") ->
                ProviderFailureKind.INVALID_REQUEST
            m.contains("http 5") || m.contains("server error") || m.contains("internal server") ||
                m.contains("service unavailable") || m.contains("bad gateway") ||
                m.contains("gateway timeout") -> ProviderFailureKind.SERVER_ERROR
            m.contains("cleartext") || m.contains("endpoint is required") ||
                m.contains("endpoint must") || m.contains("endpoint scheme") ||
                m.contains("endpoint is not a valid") || m.contains("missing a host") ||
                m.contains("endpoint rejected") || m.contains("unsupported provider") ||
                m.contains("unsupported model") ->
                ProviderFailureKind.CONFIGURATION
            // Unsupported/missing model is a configuration/request problem, not a transient transport failure.
            m.contains("model not found") || m.contains("no such model") ||
                m.contains("unsupported model") || m.contains("unknown model") ||
                m.contains("no models") || m.contains("no model configured") ->
                ProviderFailureKind.CONFIGURATION
            m.contains("connection refused") || m.contains("connection reset") ||
                m.contains("failed to connect") || m.contains("unable to resolve") ||
                m.contains("no address") || m.contains("network is unreachable") ||
                m.contains("streaming connection interrupted") || m.contains("connection interrupted") ->
                ProviderFailureKind.CONNECTION
            m.contains("http 404") ->
                ProviderFailureKind.CONFIGURATION
            else -> ProviderFailureKind.UNKNOWN
        }
    }

    /** Transient server/transport failures are eligible for another attempt. */
    fun isRetryable(kind: ProviderFailureKind): Boolean =
        kind == ProviderFailureKind.RATE_LIMIT ||
            kind == ProviderFailureKind.SERVER_ERROR ||
            kind == ProviderFailureKind.TIMEOUT ||
            kind == ProviderFailureKind.CONNECTION

    /**
     * Cross-provider failover is allowed only for clearly retryable transient
     * failures before the first token. It is never allowed for cancellation,
     * auth/config/request errors, unsupported/missing model, endpoint rejection,
     * or unknown failures (conservative: do not send content to another provider).
     */
    fun allowsFailover(kind: ProviderFailureKind): Boolean = isRetryable(kind)
}

enum class ProviderHealthStatus {
    UNKNOWN,
    HEALTHY,
    DEGRADED,
    COOLING_DOWN
}

/**
 * Pure snapshot of one provider's measured health. Cooldown is always bounded:
 * no provider is permanently disabled by stale failure state.
 */
data class ProviderHealthState(
    val status: ProviderHealthStatus = ProviderHealthStatus.UNKNOWN,
    val consecutiveFailures: Int = 0,
    val lastSuccessAtMillis: Long? = null,
    val lastFailureAtMillis: Long? = null,
    val cooldownUntilMillis: Long = 0L,
    val lastFailureKind: ProviderFailureKind? = null,
    val lastLatencyMs: Long? = null,
    val lastError: String? = null
) {
    fun isCoolingDown(nowMillis: Long): Boolean = nowMillis < cooldownUntilMillis

    fun recordSuccess(nowMillis: Long, latencyMs: Long? = null): ProviderHealthState = copy(
        status = ProviderHealthStatus.HEALTHY,
        consecutiveFailures = 0,
        lastSuccessAtMillis = nowMillis,
        cooldownUntilMillis = 0L,
        lastFailureKind = null,
        lastLatencyMs = latencyMs?.coerceAtLeast(0L),
        lastError = null
    )

    /**
     * User cancellation is not a provider failure and leaves health untouched.
     */
    fun recordFailure(
        kind: ProviderFailureKind,
        nowMillis: Long,
        message: String? = null
    ): ProviderHealthState {
        if (kind == ProviderFailureKind.CANCELLED) return this
        val failures = (consecutiveFailures + 1).coerceAtLeast(1)
        val cooldown = cooldownMillisFor(failures)
        val safeNow = nowMillis.coerceAtLeast(0L)
        return copy(
            status = if (kind == ProviderFailureKind.AUTHENTICATION) {
                ProviderHealthStatus.DEGRADED
            } else {
                ProviderHealthStatus.COOLING_DOWN
            },
            consecutiveFailures = failures,
            lastFailureAtMillis = safeNow,
            cooldownUntilMillis = safeNow + cooldown,
            lastFailureKind = kind,
            lastError = message?.take(160)
        )
    }

    val statusLabel: String
        get() = when (status) {
            ProviderHealthStatus.UNKNOWN -> "Not checked"
            ProviderHealthStatus.HEALTHY -> "Healthy"
            ProviderHealthStatus.DEGRADED -> when (lastFailureKind) {
                ProviderFailureKind.AUTHENTICATION -> "Needs credentials"
                ProviderFailureKind.RATE_LIMIT -> "Rate limited"
                ProviderFailureKind.CONFIGURATION -> "Configuration error"
                else -> "Degraded"
            }
            ProviderHealthStatus.COOLING_DOWN -> "Cooling down"
        }

    companion object {
        private const val BASE_COOLDOWN_MS = 5_000L
        private const val MAX_COOLDOWN_MS = 300_000L

        /** Bounded exponential cooldown: 5s, 10s, 20s, 40s, 80s, then capped at 5 minutes. */
        fun cooldownMillisFor(consecutiveFailures: Int): Long {
            val failure = consecutiveFailures.coerceAtLeast(1)
            val shift = (failure - 1).coerceAtMost(6)
            return (BASE_COOLDOWN_MS shl shift).coerceAtMost(MAX_COOLDOWN_MS)
        }
    }
}

/**
 * In-memory, process-scoped health store shared by routing and diagnostics.
 * It never persists raw prompts or credentials; failure text is truncated and
 * user cancellation leaves the measured state untouched.
 */
class ProviderHealthMonitor(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val states = LinkedHashMap<AiProviderType, ProviderHealthState>()
    private val _statesFlow = MutableStateFlow<Map<AiProviderType, ProviderHealthState>>(emptyMap())
    val statesFlow: StateFlow<Map<AiProviderType, ProviderHealthState>> = _statesFlow.asStateFlow()

    fun recordSuccess(
        provider: AiProviderType,
        latencyMs: Long? = null,
        nowMillis: Long = clock()
    ) {
        synchronized(lock) {
            states[provider] = (states[provider] ?: ProviderHealthState())
                .recordSuccess(nowMillis, latencyMs)
            _statesFlow.value = states.toMap()
        }
    }

    fun recordFailure(
        provider: AiProviderType,
        kind: ProviderFailureKind,
        message: String? = null,
        nowMillis: Long = clock()
    ) {
        if (kind == ProviderFailureKind.CANCELLED) return
        synchronized(lock) {
            states[provider] = (states[provider] ?: ProviderHealthState())
                .recordFailure(kind, nowMillis, message)
            _statesFlow.value = states.toMap()
        }
    }

    fun stateFor(provider: AiProviderType): ProviderHealthState =
        synchronized(lock) { states[provider] } ?: ProviderHealthState()

    fun snapshot(): Map<AiProviderType, ProviderHealthState> =
        synchronized(lock) { states.toMap() }

    fun reset() {
        synchronized(lock) {
            states.clear()
            _statesFlow.value = emptyMap()
        }
    }
}
