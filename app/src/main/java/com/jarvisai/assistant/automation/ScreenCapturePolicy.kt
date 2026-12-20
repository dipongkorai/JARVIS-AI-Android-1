package com.jarvisai.assistant.automation

/** Lifecycle of one user-approved screen-capture session (S16.1/S16.6). */
enum class ScreenCaptureState {
    IDLE,
    AWAITING_CONSENT,
    CAPTURING,
    PAUSED,
    STOPPED
}

/**
 * Pure, fail-closed state machine for screen capture.
 *
 * Rules:
 * - Capture never starts without explicit user consent (the system dialog result).
 * - A paused or stopped session never resumes implicitly.
 * - Revoked consent (or a protected screen) stops observation immediately.
 */
object ScreenCapturePolicy {

    fun afterConsentRequest(resultGranted: Boolean): ScreenCaptureState =
        if (resultGranted) ScreenCaptureState.CAPTURING else ScreenCaptureState.IDLE

    fun onRevoked(): ScreenCaptureState = ScreenCaptureState.STOPPED

    fun canObserve(state: ScreenCaptureState, screenProtected: Boolean): Boolean =
        state == ScreenCaptureState.CAPTURING && !screenProtected

    fun canAutomate(state: ScreenCaptureState, screenProtected: Boolean, accessibilityConnected: Boolean): Boolean =
        canObserve(state, screenProtected) && accessibilityConnected

    fun nextOnProtectedScreen(): ScreenCaptureState = ScreenCaptureState.PAUSED

    fun isActive(state: ScreenCaptureState): Boolean =
        state == ScreenCaptureState.CAPTURING

    /** User-requested pause. A protected screen always wins over resume. */
    fun onPause(state: ScreenCaptureState): ScreenCaptureState =
        if (state == ScreenCaptureState.CAPTURING) ScreenCaptureState.PAUSED else state

    fun onResume(state: ScreenCaptureState, screenProtected: Boolean): ScreenCaptureState =
        if (state == ScreenCaptureState.PAUSED && !screenProtected) ScreenCaptureState.CAPTURING else state
}
