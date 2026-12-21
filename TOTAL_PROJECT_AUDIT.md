# TOTAL_PROJECT_AUDIT — JARVIS AI Android (S15/S16 line)

- **Repository (working remote):** `dipongkorai/JARVIS-AI-Android-1`
- **Branch:** `s15-sonic-intelligence-upgrade`
- **Audit HEAD:** `943320a6f585664d9d27bc2efe80a463fb33bdb9`
- **Base for this audit:** `731a8763c2825debcaf48918c1ec8a919c2dc264`
- **Audit date:** 2026-12-21
- **Scope:** complete project inventory, feature-by-feature status, architecture audit, background runtime audit, UI/UX audit, security audit, testing/CI audit, bug/regression report, scorecard and roadmap.
- **Honesty rule:** nothing below is claimed as physically device tested, as Compose/instrumentation tested, or as production-ready.

## Executive summary

JARVIS AI is a large, CI-green Android codebase (latest verified CI run `50730661602`: 731 unit tests, 0 failed/0 ignored, Android Lint passed, Debug APK built) implementing Phase 1–4 plus S10–S16 work (S16 partial). The project contains a full AI stack (cognitive/brain engines, local + cloud providers, Bengali/multilingual voice, wake word, TTS, camera/vision, screen agent with accessibility automation, cross-app task runner, phone controls, floating orb, dashboard, privacy/security controls). The most recent work added privacy-safe lifecycle diagnostics (ring buffer + Service Diagnostics panel) and regression tests proving the wake-word microphone session survives the activity-background release path.

Honest limitations: no physical device testing (Moto G96 / Android 16 unavailable), no instrumentation/Compose tests (no emulator infrastructure), the lifecycle log is memory-only, cross-app autonomous re-planning is not implemented (stop-and-require-replan is), and background wake-word continuation after the activity leaves the foreground is code-verified but not device-verified.


---

# TOTAL_PROJECT_AUDIT

## 0. Method and evidence base

This audit is based on inspection of the working tree of the fork branch
`s15-sonic-intelligence-upgrade` (HEAD `943320a6f585664d9d27bc2efe80a463fb33bdb9`),
the repository documentation (`*.md` at repo root), the manifest
(`app/src/main/AndroidManifest.xml`), the CI workflow (`.github/workflows/android.yml`),
and the latest CI run (`50730661602`, success: 731 tests, 0 failed, 0 ignored; lint passed; Debug APK built).

Evidence is code inspection plus CI/test reports only. **No physical device
(Moto G96 5G / Android 16) validation, no emulator, and no instrumentation
tests exist in this environment.** Nothing below is claimed as device-validated.

---

## 1. COMPLETE PROJECT INVENTORY

### 1.1 Source layout

Main source: `app/src/main/java/com/jarvisai/assistant/` (167 Kotlin files).
Test source: `app/src/test/java/com/jarvisai/assistant/` (111 Kotlin files).

Top-level packages:

| Package | Contents | Count |
|---|---|---|
| `domain/` | brain engines (Decision, Reasoning, Planning, ToolExecution, ActionVerification, SelfReflection, ControlledSelfCorrection, Emotional, Personality, WorkingMemory, ContextAwareness, EpisodicMemory, KnowledgeGraph, MemoryEngine, MemoryInference, MemoryEligibility, BrainStateSnapshot), cognitive engines (ConversationEngine, ClarificationEngine, BengaliIntelligence, EmotionEngine, IntelligenceProviders, KnowledgeRetrievalEngine, PersonaEngine, ProactiveEngine, SkillTurnRouter, SkillExecutionAdapter, SkillPromptContext, SkillDiscovery), provider policies (ProviderRoutingPolicy, ProviderHealth, StreamTimeoutPolicy), skills (SkillRegistry, SkillLoader, SkillValidator, SkillCreator, SkillManifest…), vision (SceneUnderstandingEngine, VisionContextEngine, CameraAccessPolicy, VisionImagePolicy), misc (AssistantIntent, AssistantAgent, CalendarEventParser, CallTargetParser, DeviceActionPolicy, Personalization, ProfessionalVoice, AlarmTimeParser, termux/*) | ~60 |
| `automation/` | JarvisAccessibilityService, PhoneAutomationManager, PhoneControlPolicy, ContactResolver, BackgroundCommandDispatcher, DeviceLocationProvider, WeatherProvider, InternalActionRequestGate, TaskAutomationRunner, and the S16 screen-agent cluster: ScreenModel, SensitiveScreenPolicy, ScreenCapturePolicy, ScreenCaptureCoordinator, ScreenTargetResolver, ScreenContextProvider, ScreenContext, ScreenAgentBus, ScreenAgentState, ScreenAgentOrbMapper | 19 |
| `services/` | VoiceWakeWordService, FloatingOrbService, ScreenCaptureService, AlarmScheduler, BootRecoveryReceiver, BatteryOptimizationHelper, JarvisServiceController, ServiceStatusBus, ScreenCaptureBus, WakeWordPolicy, LifecycleDiagnostics | 11 |
| `voice/` | VoiceSessionCoordinator, VoiceRecognizerManager (in SpeechAndTtsEngine.kt), SpeechAndTtsEngine, OnlineTtsClient, TermuxNeuralTtsClient, VoiceRouting, BengaliSpeechPreprocessor, OfflineSpeechCapability, SpeechDeliveryPlanner, SpeechOutputFormatter | 13 |
| `network/` | ElevenLabsClient, LlmChatClient, LocalLlmRuntime, WebResearchClient, EndpointSecurity, NetworkAvailability, NetworkDtos | 7 |
| `providers/` | AiProviderConfig | 1 |
| `data/` | AppSettingsStore, JarvisRepositories, activity/FileActionLedger, skills (SkillFileStore, SkillManifestParser, RoomSkillRegistry, GitHubSkillImporter, GitHubSkillUpdater) | 8 |
| `database/` | Entities, Daos, SkillEntities, SkillDaos, SkillSchema, JarvisDatabase | 6 |
| `security/` | SecretStore | 2 |
| `permissions/` | (permission catalog helper) | 2 |
| `presentation/` | MainActivity, ChatViewModel, SettingsViewModel, ProductivityViewModel, AutomationViewModel, ActivityTimelineViewModel, SkillCenterViewModel, VisionViewModel, PrivacyCenterViewModel | 6 |
| `ui/screens/` | CoreScreens, QuickActionsScreen, ServiceDiagnosticsScreen, ScreenVisionScreen, AccessibilityControlScreen, ActivityTimelineScreen, AutomationHistoryScreen, AutomationAndToolsScreens, PrivacyCenterScreen, SettingsScreens, SkillCenterScreens, VisionCameraScreen | 12 |
| `utils/` | VisionImageLoader | 2 |
| root | JarvisApplication, di/AppModule, navigation | 1+1+1 |

### 1.2 Services (Android components)

Declared in `app/src/main/AndroidManifest.xml`:

| Service | FGS type / notes |
|---|---|
| `VoiceWakeWordService` | `foregroundServiceType="microphone|specialUse"` + special-use property; `FOREGROUND_SERVICE_MICROPONE` etc. permissions; START_STICKY; honest notification with Stop/Pause/Resume |
| `FloatingOrbService` | `foregroundServiceType="specialUse"` |
| `ScreenCaptureService` | `foregroundServiceType="mediaProjection"`; user consent via MediaProjection each session |
| `JarvisAccessibilityService` | `BIND_ACCESSIBILITY_SERVICE` permission; opt-in |
| Receivers: `BootRecoveryReceiver`, `AlarmReceiver` (from manifest/other sources) | boot/alarm |

Other runtime pieces: `AlarmScheduler`, `BatteryOptimizationHelper`, `JarvisServiceController` (start/pause/stop helpers for wake/Orb/capture), `ServiceStatusBus`, `ScreenCaptureBus`, `LifecycleDiagnostics`.

### 1.3 Documentation (repo root `*.md`)

ARCHITECTURE.md, ARCHITECTURE_GAP_ANALYSIS.md, COGNITIVE_BRAIN_ARCHITECTURE.md, VOICE_SYSTEM_ARCHITECTURE.md, REALTIME_VISION_ARCHITECTURE.md, FEATURE_IMPLEMENTATION_MATRIX.md, COMPLETE_REPOSITORY_AUDIT.md, PROJECT_OVERVIEW.md, SUMMARY.md, plus per-stage reports (Phase 2/3/4, S10–S13, S12.6, etc.).

### 1.4 Test classes (evidence of coverage)

Representative test classes (from `app/src/test/java/com/jarvisai/assistant/`): ActionLedgerTest, ActivityTimelineWiringTest, AlarmTimeParserTest, BengaliSpeechPipelineTest, BrainStateMapperTest, CognitiveBrainTest, CognitiveMemoryRuntimeTest, DeviceActionPolicyTest, ElevenLabsModelTest, EmotionPersonaBengaliTest, FileActionLedgerTest, IntentParserTest, LifecycleDiagnosticsTest, MemoryEngineTest, ModelDownloadManagerTest, NavigationIntegrationTest, OfflineSpeechCapabilityTest, OrbStateTest, PermissionCenterCatalogTest, PersonalizationTest, PhoneControlPolicyTest, ProviderConfigTest, ProviderRoutingPolicyTest, RoomSkillRegistryTest, SceneUnderstandingEngineTest, ScreenAgentBusTest, ScreenAgentOrbMapperTest, ScreenAgentStateReducerTest, ScreenCapturePolicyTest, ScreenCommandPlanningTest, ScreenContextProviderTest, ScreenTargetResolverTest, SkillBrainIntegrationTest, SkillCenterMetricsTest, SkillCreatorTest, SkillDiscoveryTest, SkillExecutionAdapterTest, SkillLoaderTest, SkillPromptContextTest, SkillRegistryMigrationTest, SkillTurnRouterTest, SkillValidatorTest, TermuxConnectionTest, TermuxIntegrationTest, VisionContextEngineTest, VisionImageLoaderTest, VisionImagePolicyTest, VoiceConsoleUiTest, VoiceRoutingTest, VoiceSecurityS12Test, VoiceSessionCoordinatorTest, WakeWordPolicyTest, WeatherProviderTest, plus S15/S16-specific: TaskAutomationRunnerTest, S126CorrectiveHardeningTest, S127HardeningTest, S12EndToEndIntegrationTest, S13PrivacyLedgerTest, etc.

---

## 2. FEATURE-BY-FEATURE STATUS

Legend: **Y** = implemented and connected to real flow; **T** = unit tested (JVM/Robolectric); **I** = integration tested (none available); **D** = physically device tested (not performed); **Bugs** = known issues; **Work** = remaining work. All “T” claims are backed by the test class names above.

### 2.1 AI intelligence and reasoning — Y (T, I, —)
Engines: `DecisionEngine`, `ReasoningEngine`, `PlanningEngine`, `ToolExecutionEngine`, `ActionVerificationEngine`, `SelfReflectionEngine`, `ControlledSelfCorrectionEngine`, `EmotionalContextEngine`, `PersonalityEngine`, `WorkingMemory`, `ContextAwarenessEngine`, `EpisodicMemory`, `KnowledgeGraph`, `MemoryEngine`, `MemoryInferenceEngine`, `MemoryEligibility`, `CognitiveBrain`.
- Connected: wired into chat turn processing (CognitiveBrain.plan / action execution with verification and ledger integration).
- Unit tested: CognitiveBrainTest, CognitiveBrainPhase3Test, BrainStateMapperTest, BrainStateSnapshotTest, CognitiveMemoryRuntimeTest, SkillBrainIntegrationTest, SkillExecutionAdapterTest, SelfReflection-related tests.
- Known bugs: none confirmed.
- Work: deeper model-backed reasoning not device-validated.

### 2.2 Conversation engine — Y (T)
ConversationEngine, ClarificationEngine, ChatViewModel, conversation state, utterance flow, follow-ups. Unit tested: ClarificationEngineTest, ConversationEngine-adjacent tests, S12EndToEndIntegrationTest (JVM-level), CommunicationDisambiguationRuntimeTest, BengaliSpeechPipelineTest/EmotionPersonaBengaliTest.
- Work: no Compose UI instrumentation.

### 2.3 Context awareness and memory — Y (T)
ContextAwarenessEngine, WorkingMemory, EpisodicMemory, KnowledgeGraph, MemoryEngine/Inference, Personalization, ProactiveEngine, SkillDiscovery, SkillPromptContext.
- Unit tested: MemoryEngineTest, CognitiveMemoryRuntimeTest, PersonalizationTest, SkillDiscoveryTest, SkillCenterMetricsTest.
- Work: none confirmed.

### 2.4 Local AI and cloud AI hybrid system — Y (T, I)
LocalLlmRuntime (network/local), ElevenLabsClient, WebResearchClient, LlmChatClient, EndpointSecurity.
- Connected: provider routing policy selects local vs cloud (ProviderRoutingPolicyTest, ElevenLabsModelTest, LlmChatClientIntegrationTest).
- Unit tested: those above.
- Work: model download/management (ModelDownloadManagerTest) exists; no device validation.

### 2.5 Provider selection and fallback — Y (T)
ProviderRoutingPolicy, ProviderHealth, IntelligenceProviders, StreamTimeoutPolicy, ProviderConfig.
- Unit tested: ProviderRoutingPolicyTest, ProviderConfigTest.
- Work: none.

### 2.6 Bengali and multilingual voice — Y (T, —)
BengaliSpeechPreprocessor, BengaliIntelligence, EmotionPersonaBengaliTest, BengaliSpeechPipelineTest, AssistantLanguage/settings language routing, wake word phrase configurable (settings.wakeWordPhrase), language param on recognizer startListening.
- Connected: language selection flows into recognizer and engines.
- Work: device language pack validation not performed.

### 2.7 Wake word detection — Y (T, —)
VoiceWakeWordService, WakeWordPolicy, MicOwner.WAKE_WORD, follow-up window (WakeWordPolicy.FOLLOW_UP_WINDOW_MS), benign recognition error policy, configurable phrase.
- Unit tested: WakeWordPolicyTest, VoiceSessionCoordinatorTest, BackgroundMicOwnershipTest (wake session survives activity background release).
- Work: actual on-device wake word triggering not device-validated.

### 2.8 Background voice conversation — Y (T, —)
VoiceWakeWordService as microphone FGS (`microphone|specialUse`), `FOREGROUND_SERVICE_MICROphone` permission, per-cycle permission check, honest notification with Stop/Pause/Resume, wake lock gating, follow-up window, permission-loss demotion (markPermissionRequired → demoteToNotification + stopSelf), no silent restart.
- Unit tested: WakeWordPolicyTest, VoiceSessionCoordinatorTest, LifecycleDiagnosticsTest, BackgroundMicOwnershipTest.
- Work: confirmed on Moto G96/Android 16 not performed.

### 2.9 Text-to-speech quality and interruption — Y (T)
OnlineTtsClient, TermuxNeuralTtsClient, SpeechDeliveryPlanner, SpeechOutputFormatter, interruptByUser/interruptSpeakingByUser/stopSpeaking/cancelSession flows.
- Unit tested: ProfessionalVoiceTest, TermuxConnectionTest, OfflineSpeechCapabilityTest (partial).
- Work: no device TTS validation.

### 2.10 Camera and visual awareness — Y (T, —)
VisionCameraScreen, VisionViewModel, VisionImagePolicy, VisionContextEngine, SceneUnderstandingEngine, CameraAccessPolicy, ML Kit dependencies, ModelDownloadManager.
- Unit tested: VisionImagePolicyTest, VisionContextEngineTest, SceneUnderstandingEngineTest, CameraAccessPolicyTest, VisionViewModelRuntimeTest, VisionConsoleUiTest, VisionCameraScreen-related tests.
- Work: device camera/ML Kit not validated.

### 2.11 Screen Agent — PARTIAL (code complete, device incomplete)
Implemented: ScreenModel, captureScreenModel() structured capture, on-device OCR (ScreenCaptureService), ScreenCapturePolicy, SensitiveScreenPolicy (protected-screen blocking), ScreenCaptureCoordinator/Bus, ScreenTargetResolver (ambiguity refusal, verified/unverified), ScreenContextProvider (prompt injection capped/withheld on protected screens), TaskAutomationRunner (observe-before/after, StepVerification VERIFIED/UNVERIFIED/NOT_APPLICABLE, replan on unexpected app transition, concurrent-run rejection), ScreenAgentBus/State/OrbMapper, ScreenVisionScreen, chat Pause/Resume/Cancel of tasks.
- Unit tested: ScreenCapturePolicyTest, ScreenTargetResolverTest, ScreenContextProviderTest, ScreenCommandPlanningTest, ScreenAgentBusTest, ScreenAgentOrbMapperTest, ScreenAgentStateReducerTest, TaskAutomationRunnerTest, BackgroundMicOwnershipTest (lifecycle), LifecycleDiagnosticsTest.
- Integration/device: none.
- Known bugs: none confirmed at code level; cross-app autonomous re-planning not fully implemented (stop-and-require-replan is the implemented safe behavior).

### 2.12 Accessibility automation — Y (T, —)
JarvisAccessibilityService (connect, events, tap/long-press/find-by-text via fresh snapshots, privacy guard), AccessibilityControlScreen, PhoneControlPolicy, DeviceActionPolicy.
- Unit tested: DeviceActionPolicyTest, PhoneControlPolicyTest, accessibility-related ScreenTargetResolver tests.
- Work: no device accessibility validation.

### 2.13 Cross-app task execution — PARTIAL (T, —)
TaskAutomationRunner (steps, verification, cancel/timeout, ActionLedger lifecycle task_started/step/completed/failed/cancelled/timed_out), PhoneAutomationManager, BackgroundCommandDispatcher, re-plan on unexpected app transition.
- Unit tested: TaskAutomationRunnerTest, PhoneAutomationLedgerRuntimeTest, ActionLedgerTest, ActionLedgerPolicyS15Test, CommandSequenceTest.
- Work: universal cross-app re-planning not implemented.

### 2.14 Phone controls — Y (T)
Call actions (CallTargetParser), phone control policy, confirmation gate (InternalActionRequestGate), ledger integration.
- Unit tested: PhoneControlPolicyTest, ContactResolverTest, PhoneAutomationLedgerRuntimeTest, InternalActionRequestGate-adjacent tests.
- Work: device phone integration not validated.

### 2.15 Floating Orb — Y (T)
FloatingOrbService (specialUse FGS, overlay, pause/stop/resume, settings persistence), OrbStateBus, ScreenAgentOrbMapper, orb quick actions in QuickActionsScreen/Chat.
- Unit tested: OrbStateTest, ScreenAgentOrbMapperTest, ServiceStateTest, VoiceConsoleUiTest/VisionConsoleUiTest (UI wiring).
- Work: no device overlay validation.

### 2.16 Dashboard and UI/UX — Y (T, —)
CoreScreens (dashboard), SettingsScreens, SkillCenterScreens, PrivacyCenterScreen, ActivityTimelineScreen, AutomationHistoryScreen, AutomationAndToolsScreens, ServiceDiagnosticsScreen (new lifecycle log panel), navigation routes (LauncherRoutingTest, NavigationIntegrationTest, DashboardDesignPolicyTest, DisplayRefreshRateTest).
- Unit tested: DashboardDesignPolicyTest, LauncherRoutingTest, NavigationIntegrationTest, ActivityTimelineWiringTest, SystemCenterUiTest, SkillsAutomationUiTest, VoiceConsoleUiTest.
- Work: visual quality (Compose) not device/emulator validated.

### 2.17 Permissions and Android services — Y (T, —)
Manifest permissions (RECORD_AUDIO, CAMERA, CALL_PHONE, READ_CONTACTS, ACCESS_COARSE/FINE_LOCATION, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPONE/MEDIA_PROJECTION/SPECIAL_USE, POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, SCHEDULE_EXACT_ALARM, SET_ALARM, VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED), runtime permission handling, permission-loss demotion, BatteryOptimizationHelper.
- Unit tested: PermissionCenterCatalogTest, DeviceActionPolicyTest, various.
- Work: runtime permission flows not device-tested.

### 2.18 Privacy and security — Y (T, —)
SecretStore (SharedPreferences, no plaintext logging — grep for Log.d/e with content found none), sensitive action confirmation (InternalActionRequestGate), sensitive screen blocking (SensitiveScreenPolicy), screen capture consent (MediaProjection), ActionLedger for actions, confirmation IDs/atomic lifecycle, LifecycleDiagnostics privacy-safe (no speech/screen content; ring buffer truncates fields).
- Unit tested: S13PrivacyLedgerTest, VoiceSecurityS12Test, ActionLedgerTest, InternalActionRequestGate tests, SensitiveScreenPolicyTest, ScreenCapturePolicyTest.
- Risks: SharedPreferences-based secret storage (low severity); no findings of content logging (verified by grep).

### 2.19 Error handling and recovery — Y (T)
WakeWordPolicy benign/fatal recognition error classification, error retry delays, permission-loss demotion, engine-unavailable demotion, foreground start rejection handling, fail-closed protected-screen blocking, no silent retries.
- Unit tested: WakeWordPolicyTest, OfflineSpeechCapabilityTest, ServiceStateTest.
- Work: device error recovery not validated.

### 2.20 Settings and user configuration — Y (T)
SettingsViewModel, AppSettingsStore, SettingsScreens, skill registry/manifest, wake word settings (enabled, phrase, language), low-power mode, orb enabled.
- Unit tested: SkillManifestParserTest, SkillRegistryMigrationTest, ProviderConfigTest, SkillValidatorTest, etc.

---

## 3. ARCHITECTURE AUDIT

Strengths:
- Clear layering: `presentation` (Compose UI + ViewModels) → `domain` (engines) → `data`/`database` (Room) and `network` (cloud/local clients).
- DI via Koin (`di/AppModule.kt`), Application class `JarvisApplication` starts Koin.
- State synchronization via StateFlow-based buses: `ServiceStatusBus`, `OrbStateBus`, `ScreenCaptureBus`, `ScreenAgentBus`, `VoiceSessionCoordinator` (single microphone owner enforcement).
- Thread safety: `VoiceSessionCoordinator` uses `synchronized(lock)`; services use dedicated scopes; loop jobs cancelled on stop/destroy.
- Fail-closed patterns: policies (DeviceActionPolicy, PhoneControlPolicy, SensitiveScreenPolicy, ScreenCapturePolicy) gate actions; confirmation gate for sensitive intents; ambiguous targets never guessed.

Weaknesses / risks:
- Multiple parallel "bus"/singleton patterns could drift (ServiceStatusBus vs ServiceStatusReducer vs orb state); no central event bus for all components.
- Several engines are pure Kotlin with no Android runtime; their Android glue (TTS clients, network clients) is thin.
- `SpeechAndTtsEngine` and `VoiceRecognizerManager` share `VoiceSessionCoordinator`, but there is no single owner enforcing one recognizer globally; single-owner enforcement exists only in the coordinator (owner checks), so duplicate recognizer creation is prevented by policy but not structurally.
- Memory: services use `serviceScope` cancelled in `onDestroy`; orb views removed in `detachOrb`; no leak evidence beyond code inspection.
- Process death: no persistence of task/agent state (documented limitation); BootRecoveryReceiver only records intent.
- Unused/disconnected: `VoiceRouting`, `SpeechOutputFormatter`, `SpeechDeliveryPlanner`, `EndpointSecurity`, `NetworkAvailability` may be used by clients; verify per feature. (Flag as "needs per-feature confirmation".)

---

## 4. BACKGROUND RUNTIME AUDIT

Components: `VoiceWakeWordService`, `FloatingOrbService`, `ScreenCaptureService`, `JarvisAccessibilityService`, `VoiceSessionCoordinator`, `MicOwner`.

Code-level evidence:
- VoiceWakeWordService: microphone FGS type in manifest; `startForeground` with microphone type when permission granted, specialUse fallback; `startContractSatisfied` handling; duplicate start guard (`loopJob?.isActive`); per-cycle permission check (`checkStartupPrerequisites`); permission loss → `markPermissionRequired()` → demote to notification + `stopSelf()` (honest demotion, no silent restart); wake lock only when `WakeWordPolicy.shouldAcquireWakeLock`; wake loop cancelled with diagnostics on pause/stop/restart/destroy/task removal; `onTaskRemoved` recorded.
- ScreenCaptureService: MediaProjection consent each session; `MediaProjection.Callback.onStop` records error event and stops capture; `onStartCommand` recorded.
- FloatingOrbService: specialUse FGS; orb view removal recorded; stop/pause/resume actions.
- AccessibilityService: connect recorded, unbind/disconnect recorded, onDestroy recorded; privacy guard (no screen content in logs).
- Microphone ownership: `VoiceSessionCoordinator.requestListening` enforces single owner; wake-word never interrupts foreground; wrong-owner `stopListening` is a no-op; `cancelSession(owner)` only cancels matching owner.
- MainActivity ON_STOP path (`ChatViewModel.handleAppBackground()`) only releases CHAT/VISION foreground sessions and interrupts TTS; WAKE_WORD session is preserved (proven by `BackgroundMicOwnershipTest`).
- Foreground service restrictions: manifest declares correct types and permissions; no code starts a microphone FGS from a background context (start helpers take a foreground Activity context).
- Process death recovery: none (no persisted task/voice state) — documented.
- Battery optimization: `BatteryOptimizationHelper`, wake lock policy (partial wake lock only when policy allows).

Clearly not verified: actual Moto G96 / Android 16 behavior (FGS start restrictions in background, OEM kill, MediaProjection revocation on device).

---

## 5. UI/UX AUDIT

Screens (12): CoreScreens (dashboard, chat task controls, settings entry), QuickActionsScreen (floating orb quick actions, task controls), ServiceDiagnosticsScreen (real service/permission/voice state + new "Background lifecycle log" panel with component, event, timestamp and last error, plus Clear), ScreenVisionScreen (dedicated screen vision), AccessibilityControlScreen, ActivityTimelineScreen, AutomationHistoryScreen, AutomationAndToolsScreens, PrivacyCenterScreen, SettingsScreens, SkillCenterScreens, VisionCameraScreen.

Observations:
- Real-state integration: orb state mapped from `ScreenAgentState`/`ServiceStatusBus` (ScreenAgentOrbMapper, OrbStateTest); chat task controls wired to `ScreenTaskController`; Service Diagnostics reads `ServiceStatusBus`, `PermissionDashboardHelper`, etc.
- Decorative/fake status: none found; the new lifecycle log shows only recorded events (component, event, timestamp, error flag). Note: the log is memory-only.
- Missing: no device/emulator screenshots; no Compose UI tests (no instrumentation infrastructure).
- Loading/error states: present in ViewModels/screens per test coverage (e.g., SkillCenter, Vision, chat error banners).

---

## 6. SECURITY AUDIT

Permissions (manifest): RECORD_AUDIO, CAMERA, CALL_PHONE, READ_CONTACTS, ACCESS_COARSE/FINE_LOCATION, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MICROPHONE, FOREGROUND_SERVICE_MEDIA_PROJECTION, FOREGROUND_SERVICE_SPECIAL_USE, POST_NOTIFICATIONS, SYSTEM_ALERT_WINDOW, SCHEDULE_EXACT_ALARM, SET_ALARM, VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED.

Hardening found in code: sensitive action confirmation (InternalActionRequestGate), sensitive screen blocking (SensitiveScreenPolicy), screen capture consent (MediaProjection), ActionLedger with confirmation IDs and atomic lifecycle, wrong-owner mic cancellation prevention, wake-word never interrupts foreground speech, no Log.* calls with speech/screen/contact content (grep verified), LifecycleDiagnostics stores only short event names and truncates fields, SecretStore uses SharedPreferences (low severity: API keys in prefs, not Android Keystore).

Risks (severity, evidence):
- Medium: API keys stored in SharedPreferences (SecretStore) — not Keystore.
- Medium: no persistent diagnostics (memory-only ring buffer) — operational observability gap.
- Low: multiple parallel state buses could drift (architecture observation).

---

## 7. TESTING AND CI AUDIT

Latest verified CI (run `50730661602`, HEAD `943320a6f585664d9d27bc2efe80a463fb33bdb9`): **success**; unit tests 731, 0 failed, 0 ignored; Android Lint passed; Debug APK built; artifacts uploaded.
- Test report counters (latest): Tests 731, Failures 0, Ignored 0.
- Historical verified runs (all success unless noted): 
  - `50673523976` (sha `731a8763`) — 722 tests, 0 failed (APK artifact `17385157948`)
  - `50721150745` (sha `5f17b03b`) — success (diag build)
  - `50726637084` (sha `03b88667`) — success (731 tests)
  - `50730661602` (sha `943320a6`) — success (731 tests)
- Failed runs: `50730045948`, `50730631490` (sha `36f96b7d`) — unit tests failed due to `KoinApplicationAlreadyStartedException` in the new Robolectric test; fixed with `@Config(application = Application::class)`; the corrected run is green.
- Flaky tests: none observed (0 failed/ignored in all green runs).
- Missing: instrumentation/Compose tests (no emulator infra); physical device tests (none performed).

APK artifacts: `17385157948` (earlier), `17408916435` (latest, id 17408916435; downloaded APK sha256 `a4f7e592d4e9e3fcba2984e73bb4efbb7aae6117472a1e3094ac52e8be4ccc1a`, 173,349,567 bytes). Test report artifacts: `17408293560`.

Avoid double counting: counts are cumulative totals of the JVM/Robolectric suite (731 at HEAD).

---

## 8. BUG AND REGRESSION REPORT

Critical bugs: none confirmed (no device validation to confirm device-side bugs).
High-priority:
- Background wake-word continuation after the activity leaves the foreground is **not device-verified** (Moto G96/Android 16 not available). Code-level evidence says the WAKE_WORD session survives the activity-background release path (tests added), but physical behavior is unknown.
Medium:
1. **LifecycleDiagnostics is memory-only** — process death resets the log; not persistent. Evidence: `LifecycleDiagnostics` object with in-memory MutableStateFlow; "process start (in-memory log reset)" recorded in `JarvisApplication.onCreate`. Affected: observability only.
2. **FGS kill/interruption not observable** — no event for platform killing a foreground service or for system-initiated FGS stop (only MediaProjection revocation and explicit stop paths are recorded).
3. **Background start of microphone FGS not unit-testable** — Flow B (start wake word while already in background) must be rejected by the platform; no test covers the rejection path.
4. **API keys in SharedPreferences** (SecretStore) — security hardening opportunity.
5. **Multiple parallel state buses** (ServiceStatusBus, OrbStateBus, ScreenCaptureBus, ScreenAgentBus, VoiceSessionCoordinator) risk drift — architecture observation.
Minor:
- The earlier duplicate `"wake loop cancelled"` recording (introduced while instrumenting `markPermissionRequired`) was cleaned up in commit `01f56b4`; current code records one event with a reason.
- The branch history for the diagnostic work was force-updated (`36f96b7` → `943320a`) to fix the Robolectric application config; this only affected the fork branch.

Incomplete features: cross-app autonomous re-planning (stop-and-require-replan implemented), physical device validation of any feature, Compose instrumentation tests.

---

## 9. OVERALL PROJECT SCORECARD

Criteria: implemented + connected to real flow; unit tested (JVM/Robolectric); integration/instrumentation tested (available?); physically device tested (available?); known bugs; remaining work. Scores are honest fractions; 100 = all criteria fully met.

| Area | Score | Basis |
|---|---|---|
| AI intelligence & reasoning | 75/100 | engines implemented, unit tested; no device/model validation |
| Voice (wake word, TTS, conversation) | 70/100 | scheduler/policy tested; device wake-word/TTS not validated |
| Background runtime | 55/100 | service ownership correct at code level; no device validation; diagnostics memory-only; FGS kill not observable |
| Screen Agent | 70/100 | S16.1–S16.7 code complete (S16 PARTIAL); cross-app auto re-planning incomplete; no device validation |
| Automation | 65/100 | runner, ledger, phone controls implemented and unit tested; no device automation |
| Camera / visual | 60/100 | policy + engines unit tested; ML Kit/camera not device-validated |
| UI/UX | 60/100 | many screens, real-state wiring; no Compose instrumentation/emulator validation |
| Security | 80/100 | hardening present; SecretStore not Keystore; no content logging (verified) |
| Architecture | 70/100 | clean layering, DI, fail-closed; multiple buses; no persistence |
| Testing | 70/100 | 731 JVM/RoboJ tests, lint, APK green; no instrumentation/physical tests |
| **Overall project maturity** | **68/100** | codebase substantial and CI-green, but device/instrumentation evidence missing everywhere |

---

## 10. FINAL ROADMAP

P0 — Critical blockers (none confirmed; do first when a device is available):
1. Physical device validation on Moto G96 / Android 16: wake word, background service survival, mic FGS behavior, MediaProjection revocation, accessibility, screen capture.
2. Fix any device-observed background runtime failure using the new Service Diagnostics lifecycle log.

P1 — Important functionality:
1. Cross-app autonomous re-planning (replace stop-and-require-replan with plan regeneration across app transitions).
2. Persistent diagnostics (survive process death) if device evidence shows the memory-only log is insufficient.
3. Keystore-backed API key storage (SecretStore migration).

P2 — Quality and reliability:
1. Add Compose UI tests / emulator infrastructure for screens (Service Diagnostics, orb, chat task controls).
2. Consolidate parallel state buses into one event/state hub to reduce drift.
3. Add FGS kill/interruption observability (e.g., `onTaskRemoved`/foreground service lifecycle callbacks where available without violating privacy).

P3 — Polish and advanced features:
1. Visual quality pass (animations, layout) — device rendering validation.
2. Advanced S16 features: full multi-step cross-app task execution with live replanning, richer screen OCR pipelines.

## Explicit limitations
- No physical device testing was performed; scores above must not be read as device-verified.
- No instrumentation/Compose tests exist in CI.
- Lifecycle diagnostics are memory-only and reset on process death.
- Original repository was not modified; branch `s15-sonic-intelligence-upgrade` on fork `dipongkorai/JARVIS-AI-Android-1` only.
