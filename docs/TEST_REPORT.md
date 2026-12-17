# Test & Build Verification Report

## Included Automated Tests (`app/src/test/java/com/jarvisai/assistant/`)

1. `IntentParserTest.kt` — multilingual allowlisted commands (English, Bengali, Hindi), YouTube voice search extraction, note capture, confirmation-gated Call/SMS intents, and rejection of arbitrary unsafe strings.
2. `LlmChatClientIntegrationTest.kt` — OkHttp `MockWebServer` verification of SSE streaming, OpenRouter headers, retry logic on transient HTTP 500 errors, and `/models` parsing.
3. `ProviderConfigTest.kt` — all 7 providers, isolated Keystore slots, custom endpoint normalization, and `en-US` / `bn-BD` / `hi-IN` mapping.
4. `ElevenLabsModelTest.kt` — `eleven_multilingual_v2` payload serialization and voice discovery parsing.
5. `VoiceRoutingTest.kt` (9 tests) — bn-BD priority, offline-only-when-measured, network-only voice honesty, ElevenLabs enable/key fallback, online preference fallback, English fallback, unavailable state, and locale short codes.
6. `ServiceStateTest.kt` (5 tests) — Running / Paused / Stopped / Permission Required transitions, recoverable errors, and restart semantics.
7. `OrbStateTest.kt` (4 tests) — brain visual-state transitions, all orb states, waveform clamping, and waveform clearing on inactive states.
8. `CognitiveBrainTest.kt` (4 tests) — offline local command routing, localized offline response, Research routing and specialist provider routing.

**Total: 34 JVM unit tests defined** (4 `IntentParserTest` + 3 `LlmChatClientIntegrationTest` + 3 `ProviderConfigTest` + 2 `ElevenLabsModelTest` + 9 `VoiceRoutingTest` + 5 `ServiceStateTest` + 4 `OrbStateTest` + 4 `CognitiveBrainTest`).

## Included Android Instrumentation Tests (`app/src/androidTest/`)

- `ManifestIntegrityTest.kt` — verifies both foreground services are declared non-exported with the microphone/special-use types, required permissions are present, and the boot receiver is non-exported.

Run on a device or emulator with:

```sh
./gradlew connectedAndroidTest
```

## Build Verification Status

- **Local environment:** `./gradlew testDebugUnitTest lintDebug assembleDebug` could not start because this workspace has no `java` executable; `ANDROID_HOME` and `ANDROID_SDK_ROOT` are unset. No local test or build success is claimed.
- **Brain animation implementation:** all 34 JVM unit tests, Android lint, and Debug APK build passed for source commit `12d1639`. [View the CI run](https://github.com/dipongkorray553-crypto/JARVIS-AI-Android/actions/runs/49994093603). APK and test reports were uploaded as workflow artifacts.
- **Device profiling:** frame-time, thermal and battery measurements remain unverified because no Android device/emulator is connected in this workspace. The animation's low-power frame limits are implementation settings, not measured performance claims.

See `docs/MASTER_UPDATE.md` for the complete change report and build limitations.
