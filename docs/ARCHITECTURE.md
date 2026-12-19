# Architecture Guide

JARVIS AI follows **MVVM + Clean Architecture** principles with unidirectional data flow (`StateFlow`).

## Package Breakdown
- `di/` — `AppModule.kt` configures Koin dependency injection for singletons and ViewModels.
- `security/` — `SecretStore.kt` wraps `AndroidKeyStore` (`AES/GCM/NoPadding`, 256-bit key) with isolated key slots per provider.
- `database/` — Room database (`JarvisDatabase`) storing conversations, messages, notes, reminders, user memory facts, and ElevenLabs voice profiles.
- `providers/` — Typed definitions for OpenAI, Groq, OpenRouter, DeepSeek, Mistral, Together AI, and Cerebras.
- `network/` — `LlmChatClient` (OkHttp SSE streaming + retries), `ElevenLabsClient`, `WebResearchClient`, and `OnlineTtsClient` (configurable cloud TTS with validated network checks).
- `domain/` — `CognitiveBrain` produces pure routing plans; `AssistantIntent` and `IntentParser` enforce strict client-side allowlists (never executing arbitrary AI model output). `domain/activity/ActionLedger.kt` defines the closed, privacy-safe ledger event model, allowlist mapping, JSONL validation and deterministic export.
- `domain/VisionContextEngine`, `domain/vision/SceneUnderstandingEngine` and CameraX/ML Kit — local face, object-detection/tracking and OCR observations feed cautious responses to `CognitiveBrain`; frame data is transient, camera activation is user initiated and frames are never uploaded. See `docs/REALTIME_VISION_ARCHITECTURE.md`.
- `voice/` — `VoiceRecognizerManager` (multilingual STT + RMS stream), `SpeechAndTtsEngine` (hybrid output), `TtsVoiceInspector` (installed voice measurement), pure `VoiceRouting` (routing decisions), `VoiceSessionCoordinator` (single microphone owner/session/interruption state machine), and `OfflineSpeechCapability` (honest measured offline TTS/STT status). See `docs/VOICE_SYSTEM_ARCHITECTURE.md`.
- `data/preferences/` — `AppSettingsStore` persists language, engine, voice, gestures, desired service state, and opt-in boot recovery.
- `data/activity/` — `FileActionLedger` persists the bounded (500-event) JSONL action ledger at app-private `filesDir/activity/action_ledger.jsonl` through a single serialized writer. Corrupt/truncated lines are skipped and compacted on load; I/O failures are isolated from device actions.
- `automation/` — `PhoneAutomationManager` and `JarvisAccessibilityService`; `BackgroundCommandDispatcher` records pending WhatsApp draft review requests before opening the confirmation UI.
- `services/` — `FloatingOrbService` (`WindowManager` overlay), `VoiceWakeWordService` (foreground mic service driven by pure `WakeWordPolicy`), `JarvisNotificationListenerService`, `ServiceStatusBus` (shared explicit states), `JarvisServiceController` (single control path), `BatteryOptimizationHelper`, and opt-in `BootRecoveryReceiver`.
- `presentation/` — `MainActivity` and ViewModels (`ChatViewModel`, `SettingsViewModel`, `ProductivityViewModel`, `AutomationViewModel`, `ActivityTimelineViewModel`).
- `ui/` — Material 3 theme, reusable HUD components, state-driven `HolographicBrain` and `JarvisReactorOrb`, `OrbStateBus` / `OrbStateReducer`, and Jetpack Compose screens including Service Diagnostics, Quick Actions, Skills Center, Module Launcher and Activity Timeline.

## Shared State Boundaries
- **Voice:** `SpeechAndTtsEngine` publishes measured `VoiceStatusSnapshot` (including offline STT/TTS honesty fields) and the shared `VoiceSessionCoordinator` publishes `VoiceSessionSnapshot`; settings, diagnostics and voice/camera screens consume the same snapshots.
- **Vision:** `CurrentFrameStore` holds the transient latest `SceneFrame`; `SceneUnderstandingEngine` rejects stale frames/OCR and summarizes only on-device detections with unknown/uncertain distinctions.
- **Services:** `ServiceStatusBus` publishes `RUNNING`, `PAUSED`, `STOPPED`, or `PERMISSION_REQUIRED` plus runtime detail, last error, FGS/wake-lock flags, and update time.
- **Orb:** `OrbStateBus` publishes `IDLE`, `LISTENING`, `THINKING`, `REASONING`, `PROCESSING`, `RESPONDING`, `SPEAKING`, `WAKE_WORD`, `VISION`, `ANALYZING`, `ERROR`, `OFFLINE`, `STOPPED` and low-power mode; the in-app orb and floating overlay react to the same state. Wake-service updates use `applyWakePhase` and cannot overwrite active foreground chat/vision states.
- **Brain routing:** `CognitiveBrain` decides between a local allowlisted action, online research, an online specialist prompt, or a localized offline response. `NetworkAvailability` only reports validated internet; Android actions and network I/O stay outside the pure domain policy.
- **Activity ledger:** `PhoneAutomationManager` records real intent/direct-control outcomes, pending sensitive requests, confirmed executions and cancellations through the allowlisted `ActionLedgerPolicy`; identifiers and display labels are fixed, so raw prompts, messages, phone numbers, contacts, notes, search queries and API keys never enter storage or export. `ActivityTimelineViewModel` merges those local ledger events with the existing Room `skill_executions` audit rows read-only (no duplicate Room writes), derives real filter counts, exports privacy-safe JSON, and clears only the local ledger file after confirmation. Room Skill audit rows and schema/provenance stay untouched.

## Testability Rule
Decision logic that does not need Android APIs (`VoiceRouting`, `VoiceSessionCoordinator`, `OfflineSpeechCapability`, `WakeWordPolicy`, `SceneUnderstandingEngine`, `ObjectDetectionMapper`, `CurrentFrameStore`, `ServiceStateReducer`, `ActionLedgerPolicy`, orb state/waveform helpers) stays in pure Kotlin files under `src/main` and is covered by JVM unit tests. Android-facing wrappers remain thin.
