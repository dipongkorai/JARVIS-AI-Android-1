# Master Update — Change Report

## 2026-12-17 — Background voice workflow and live activity

- Background voice now reports when it is working on a request in the foreground notification and the home screen's Live Activity card.
- After the wake phrase, the voice service accepts follow-up commands for 45 seconds before returning to wake-phrase-only monitoring; unrecognized follow-up speech is not sent to arbitrary device actions.
- Explicit short command chains separated by “then” / “and” or Bengali “তারপর” execute in order and report each step in the foreground notification and Live Activity card. Pause / Cancel task now cancels the active command coroutine. Chains with a sensitive action before their final step are rejected before any action runs; a final call/message action is shown for review and confirmation.
- The assistant prompt now encourages warm, emotionally considerate replies, short clarifying questions for ambiguous requests, and honest reporting of action outcomes without claiming human feelings or consciousness.
- Added an English WhatsApp voice command (`Send WhatsApp message to NAME saying MESSAGE`) and the colon-delimited form. A background request opens a JARVIS review prompt; after confirmation, Accessibility can search WhatsApp or WhatsApp Business and prepare a draft. The user checks the contact and text and taps Send in WhatsApp.
- The Live Activity card follows the existing dark holographic theme and reflects voice, response generation and background service state, inspired by the task/status layout in the provided Archer AI video.
- The WhatsApp UI automation depends on the current WhatsApp accessibility labels and may need adjustment if the app changes. This environment has no Android SDK, so the Android build was not run; no tests were run for this change.

This update was applied in place to the original JARVIS AI project. The original uploaded ZIP was **not modified**. All existing screens, providers, keys, Room entities, branding assets, Koin modules, and Gradle wrapper files are preserved.

## 1. Hybrid Bengali voice

- `AssistantLanguage.fromCode()` maps `bn-BD` first and accepts `bn-IN` / `bn` variants. English (`en-US`) and Hindi (`hi-IN`) remain first-class locales.
- `TtsVoiceInspector` measures the **installed** Android `TextToSpeech` engine:
  - reports a voice only when `isLanguageAvailable()` succeeds;
  - reports **offline** only when a concrete non-network voice exists;
  - exposes installed voice names and a voice-installation/settings shortcut.
- `VoiceRouting.choose()` is a pure, JVM-tested decision model:
  - Android system TTS primary;
  - online cloud TTS fallback with a configurable endpoint;
  - ElevenLabs only when explicitly selected, enabled, and keyed;
  - English fallback when the requested locale is unavailable;
  - `NONE` instead of a false “online/offline” claim when nothing works.
- `SpeechAndTtsEngine` now measures status before speaking, applies speed and pitch, uses the selected system voice, and falls back gracefully after ElevenLabs or network failures.
- Settings provide language, engine, system voice, speed, pitch, ElevenLabs enable/key/profile, online endpoint, and honest current-mode status.

## 2. Reliable foreground services

- `ServiceStatusBus` introduces `RUNNING`, `PAUSED`, `STOPPED`, and `PERMISSION_REQUIRED`; notifications, dashboard, and orb consume the same state.
- Notifications provide Open, Pause/Resume, and Stop controls with `PendingIntent.FLAG_IMMUTABLE`; resume uses `getForegroundService()` on API 26+.
- `VoiceWakeWordService`:
  - uses one injected `VoiceRecognizerManager`, waits while the visible Voice Console owns the mic, and cancels/recreates only one recognition loop;
  - uses `FOREGROUND_SERVICE_TYPE_MICROPHONE` when the mic is granted and a **special-use** status FGS when permission is missing (never starts a microphone FGS without the grant);
  - holds a timed partial wake lock for screen-off operation where Android permits;
  - supports start, pause, resume, stop, and explicit restart without duplicate capture.
- `FloatingOrbService`:
  - uses `TYPE_APPLICATION_OVERLAY` with `SYSTEM_ALERT_WINDOW` checks;
  - revalidates permission on every start/resume/restart and detaches the view if revoked;
  - observes gesture and low-power settings live;
  - supports explicit restart of the overlay window.
- `JarvisServiceController` centralizes all service actions and records errors against the correct service.
- `BootRecoveryReceiver` is opt-in (`resumeAfterBoot`) and only records a pending-recovery flag. Android 14+ forbids starting a microphone foreground service directly from `BOOT_COMPLETED`, so `MainActivity` restores wake word **and** orb at the next user-initiated app launch, only when their desired-state settings are enabled and permissions remain valid.
- `BatteryOptimizationHelper` opens system battery settings with guidance; no hidden battery-exemption request is made.
- **Honesty note:** after an explicit Android **Force Stop**, no third-party app can restart itself. Reopen JARVIS to restore services.

## 3. Holographic floating orb

- `JarvisReactorOrb` is state-driven: Idle, Listening, Processing, Speaking, Error, and Stopped.
- Visuals include a glowing radial core, three counter-rotating gradient rings, orbiting particles, and a sound-reactive waveform driven by the shared RMS bus.
- Cyan / electric-blue / purple palette retained; red/amber error state and dimmed stopped state added.
- Low-power mode reduces particle count and rotation speed.
- `FloatingOrbService` supports drag, single-tap quick actions, and opt-in double-tap / long-press gestures.
- The in-app orb and floating overlay share `OrbStateBus`, so they cannot disagree about state.

## 4. Diagnostics dashboard

New `Service Diagnostics` tile/screen shows:

- voice and orb foreground-service states;
- microphone, overlay, and notification permissions;
- Bengali (`bn-BD`) voice availability and offline status;
- selected engine, current voice mode, network status, and voice note;
- battery optimization state and wake-word status;
- wake-lock and foreground-notification state;
- last service error and last status update;
- restart, pause/resume, Bengali voice installer, and battery-settings actions.

## 5. Tests, CI, and docs

- Added JVM tests: voice routing (9), service state (5), orb state (3); existing intent/provider/network tests retained (29 JVM tests total).
- Added `ManifestIntegrityTest` Android instrumentation test for FGS declarations, permissions, and boot receiver export status.
- CI now installs Android SDK 35 and Build Tools 35.0.0 before `testDebugUnitTest`, `lintDebug`, and `assembleDebug`.
- New documentation: this file, expanded voice/service/permission notes in existing docs, and an updated test report.

## Build verification limitations

- The local environment used for this update has **no Android SDK** (`ANDROID_HOME` / `ANDROID_SDK_ROOT` unset and no `android.jar`). A real Gradle invocation failed at task dependency resolution with `SDK location not found`.
- Therefore `testDebugUnitTest`, `lintDebug`, and `assembleDebug` were **not verified locally** in this environment and are not claimed as passing.
- The pure Kotlin/JVM decision logic was compiled with `kotlinc` and executed successfully: **17 tests passed**.
- GitHub Actions is configured to perform the authoritative Android SDK build and test verification on every push/PR.
