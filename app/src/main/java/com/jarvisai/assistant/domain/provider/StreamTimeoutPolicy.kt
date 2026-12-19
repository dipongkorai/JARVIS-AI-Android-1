package com.jarvisai.assistant.domain.provider

/**
 * Pure timing rules for bounded streaming. Times are monotonic nanoseconds so
 * wall-clock changes cannot extend or shorten a timeout.
 */
object StreamTimeoutPolicy {
    const val DEFAULT_FIRST_TOKEN_TIMEOUT_MS = 25_000L
    const val DEFAULT_IDLE_TIMEOUT_MS = 30_000L
    const val MAX_POLL_MILLIS = 100L

    const val MESSAGE_FIRST_TOKEN_TIMEOUT = "Request timed out before the first token."
    const val MESSAGE_IDLE_TIMEOUT = "Streaming connection interrupted: idle timeout."

    fun toNanos(millis: Long): Long = millis.coerceAtLeast(0L) * 1_000_000L

    fun deadlineNanos(nowNanos: Long, timeoutMillis: Long): Long =
        nowNanos + toNanos(timeoutMillis)

    fun hasExpired(deadlineNanos: Long, nowNanos: Long): Boolean = nowNanos >= deadlineNanos

    /** Sleep at most this long before rechecking the deadline; never zero or negative. */
    fun nextPollMillis(deadlineNanos: Long, nowNanos: Long, maxPollMillis: Long = MAX_POLL_MILLIS): Long {
        val remainingMs = (deadlineNanos - nowNanos) / 1_000_000L
        return remainingMs.coerceIn(1L, maxPollMillis.coerceAtLeast(1L))
    }

    /** First-token timeout is distinct from an idle stream that already produced tokens. */
    fun failureMessage(gotFirstToken: Boolean): String =
        if (gotFirstToken) MESSAGE_IDLE_TIMEOUT else MESSAGE_FIRST_TOKEN_TIMEOUT

    fun failureKind(): ProviderFailureKind = ProviderFailureKind.TIMEOUT
}
