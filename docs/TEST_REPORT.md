# Test & Build Verification Report

## Included Automated Tests (`app/src/test/java/com/jarvisai/assistant/`)

1. `IntentParserTest.kt` — multilingual allowlisted commands (English, Bengali, Hindi), YouTube voice search extraction, note capture, confirmation-gated Call/SMS intents, and rejection of arbitrary unsafe strings.
2. `LlmChatClientIntegrationTest.kt` — OkHttp `MockWebServer` verification of SSE streaming, OpenRouter headers, retry logic on transient HTTP 500 errors, and `/models` parsing.
3. `ProviderConfigTest.kt` — all 7 providers, isolated Keystore slots, custom endpoint normalization, and `en-US` / `bn-BD` / `hi-IN` mapping.
4. `ElevenLabsModelTest.kt` — `eleven_multilingual_v2` payload serialization and voice discovery parsing.
5. `VoiceRoutingTest.kt` (9 tests) — bn-BD priority, offline-only-when-measured, network-only voice honesty, ElevenLabs enable/key fallback, online preference fallback, English fallback, unavailable state, and locale short codes.
6. `ServiceStateTest.kt` (5 tests) — Running / Paused / Stopped / Permission Required transitions, recoverable errors, and restart semantics.
7. `OrbStateTest.kt` (3 tests) — all six orb visual states, waveform clamping, and waveform clearing on inactive states.

**Total: 29 JVM unit tests defined** (4 `IntentParserTest` + 3 `LlmChatClientIntegrationTest` + 3 `ProviderConfigTest` + 2 `ElevenLabsModelTest` + 9 `VoiceRoutingTest` + 5 `ServiceStateTest` + 3 `OrbStateTest`).

## Included Android Instrumentation Tests (`app/src/androidTest/`)

- `ManifestIntegrityTest.kt` — verifies both foreground services are declared non-exported with the microphone/special-use types, required permissions are present, and the boot receiver is non-exported.

Run on a device or emulator with:

```sh
./gradlew connectedAndroidTest
```

## Build Verification Status (Local Environment)

- **Gradle Wrapper:** `bash gradlew --version` executed cleanly (Gradle 8.9, OpenJDK 21 locally; CI uses JDK 17).
- **Pure JVM decision logic:** compiled with `kotlinc` and executed with JUnit 4 — **17 tests passed** (`VoiceRoutingTest`, `ServiceStateTest`, `OrbStateTest`).
- **Full Android build / unit task / lint:** **NOT VERIFIED LOCALLY**. `bash gradlew --no-daemon testDebugUnitTest` failed with `SDK location not found. Define a valid SDK location with an ANDROID_HOME environment variable or by setting the sdk.dir path ... local.properties` (`ANDROID_HOME` / `ANDROID_SDK_ROOT` unset; no `android.jar` installed).
- **`assembleDebug`:** **NOT VERIFIED LOCALLY**. `bash gradlew --no-daemon assembleDebug` failed with the identical `SDK location not found` error. No successful APK build is claimed.
- **Authoritative verification:** GitHub Actions (`.github/workflows/android.yml`) installs Android SDK 35, then runs `testDebugUnitTest`, `lintDebug`, and `assembleDebug` and uploads the APK plus test reports.

See `docs/MASTER_UPDATE.md` for the complete change report and build limitations.
