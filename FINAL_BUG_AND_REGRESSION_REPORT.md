# FINAL_BUG_AND_REGRESSION_REPORT

Scope: comparison of the audited baseline (`943320a6f585664d9d27bc2efe80a463fb33bdb9` + `TOTAL_PROJECT_AUDIT.md`) against the final HEAD `3afaee651edb103a4e88b818653d96e275ba81b0`. This execution changed no production code.

## Critical bugs
None confirmed at code level (no device validation to confirm device-side bugs).

## High-priority
1. Background wake-word continuation after the activity leaves the foreground is code-verified but not device-verified (Moto G96 / Android 16 unavailable). Evidence: `BackgroundMicOwnershipTest.wakeWordSessionSurvivesActivityBackgroundRelease` proves the WAKE_WORD session survives the ON_STOP release sequence; no physical test exists.
2. Lifecycle diagnostics are memory-only (reset on process death). Evidence: `LifecycleDiagnostics` uses in-process MutableStateFlow; "process start (in-memory log reset)" recorded in `JarvisApplication.onCreate`.

## Medium
1. FGS kill/interruption by the platform is not observable (only explicit stop and MediaProjection revocation are recorded).
2. Flow B (start Wake Word while already in background) is not unit-testable; the platform must reject the background microphone FGS start — code does not attempt to bypass it.
3. API keys are stored via SharedPreferences (`SecretStore`), not Android Keystore.
4. Multiple parallel state buses (ServiceStatusBus, OrbStateBus, ScreenCaptureBus, ScreenAgentBus, VoiceSessionCoordinator) risk drift.

## Low
- Duplicate `"wake loop cancelled"` recording (introduced during diagnostics work) was cleaned up in commit `01f56b4`.
- The diagnostic branch history was force-updated (`36f96b7` → `943320a`) to fix a Robolectric Koin test failure via `@Config(application = Application::class)`; no production behavior affected.

## Regressions
None found. The two failed CI runs (`50730045948`, `50730631490`) were caused by the new Robolectric test missing `@Config(application = Application::class)`; the corrected run is green.

## Unchanged-but-verified safeguards
- Wrong-owner mic cancellation prevention (wake-word never interrupted by foreground chat/vision).
- Bounded recognizer error backoff (exponential, capped) and pause after max consecutive recoverable errors.
- Consent-gated cross-provider failover (default DISABLED).
- Protected-screen blocking, sensitive action confirmation, ActionLedger lifecycle.
