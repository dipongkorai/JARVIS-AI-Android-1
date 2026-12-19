# S11 — Local Action Timeline & Privacy Ledger

Branch: `s11-action-timeline`  
Base commit: `5f6bb6a45c830d1504d0d1f9758e4ab8ac553d36`  
Verified implementation commit: `3418d6a9eea19bf7d73de71ffc221318b0e066e7`

## Scope delivered

S11 adds a local, bounded, privacy-safe action timeline that merges:

1. real device action and sensitive-confirmation outcomes recorded locally by the automation layer, and
2. existing Room `SkillExecutionEntity` audit rows projected **read-only** into timeline events.

The timeline is reachable from the Home Dashboard recent-activity feed (`VIEW ALL`) and the Module Launcher (20 tiles, Home + Module Launcher navigation verified by runtime/wiring tests). Filters, real summary counts, privacy-safe JSON export and confirmed ledger-only clearing are implemented.

No Room entities, DAOs, migrations, schema JSONs or schema provenance were changed. No dependencies, permissions, database version or protected S10.3 files were changed. S12 was not implemented.

## Implementation

### Pure allowlist model — `domain/activity/ActionLedger.kt`

- Closed `LedgerCategory` (`action`, `confirmation`, `skill`) and `LedgerOutcome` (`succeeded`, `failed`, `awaiting_confirmation`, `confirmed`, `cancelled`) wire enums.
- `LedgerEvent` contains only `id`, `timestampMillis`, `category`, allowlisted `action` id, fixed `label`, `outcome` and optional Skill id. It has no field for prompts, messages, phone numbers, contacts, notes, search queries, API keys or other user payloads.
- `ActionLedgerPolicy` is the only constructor surface for events:
  - maps every `AssistantIntent` (including `take_screenshot` and `open_power_menu`) to a fixed action id and label;
  - maps pending sensitive requests, confirmed executions and cancellations for Call, SMS, WhatsApp video call and WhatsApp message;
  - maps direct controls (`set_volume`, `set_brightness`, flashlight, battery check);
  - projects Room Skill audit rows using fixed labels/outcomes and a sanitized/truncated `skillId`;
  - never accepts raw request text, message bodies, phone numbers, contacts, notes or search queries.
- `ActionLedgerPolicy.isValid` validates structural and allowlist invariants. Skill events require a valid Skill category/action/label and bounded control-free `skillId`; non-Skill events must not carry a `skillId`; unknown labels/actions/outcomes are rejected.
- `ActionLedgerJson` encodes/decodes JSONL events, drops tampered/malformed lines, and exports deterministic `jarvis-action-timeline` v1 JSON containing only allowlisted valid events.

### Persistent bounded storage — `data/activity/FileActionLedger.kt`

- Append-only JSONL file at app-private `filesDir/activity/action_ledger.jsonl` with default cap of 500 events (`ActionLedgerPolicy.MAX_EVENTS`).
- Single serialized worker coroutine processes append/clear/barrier commands from an unlimited channel. `record()` is non-blocking, never throws, rejects non-allowlisted events before they can reach memory/disk/export, and does not block real device actions.
- Writes use a temp-file rewrite with fallback; files larger than the cap or containing corrupt/tampered lines are compacted on load.
- Corrupt/truncated lines are skipped while valid surrounding records are retained. Any load/write I/O failure is isolated.
- `clear()` deletes only the ledger file (and clears in-memory state only on success); an already-empty or missing ledger is safe. Sibling files/directories and Room data are untouched.
- `awaitIdle()` provides a deterministic test barrier after queued writes.

### Automation wiring

- `PhoneAutomationManager` receives an `ActionLedger` via Koin.
  - `execute()` records exactly one event per real intent attempt (action outcome or pending confirmation) through `recordAudit`/policy helpers.
  - Direct controls (`setVolumePercent`, `setBrightnessPercent`, `setFlashlight`, `readBatteryStatus`) record exactly one action event each; private core helpers prevent duplicate flashlight/battery events.
  - Sensitive flows record pending request when awaiting confirmation, cancellation when dismissed, and confirmed/failed outcomes only through `executeConfirmed*`.
  - `DeviceActionPolicy` remains the final authority; sensitive actions still require explicit user confirmation before execution.
- `ChatViewModel` records WhatsApp pending requests, cancellation and confirmed executions through the manager hooks.
- `AutomationViewModel` records cancellation in `dismissPending`; `runIntent`/`confirmAction` flow through the manager.
- `BackgroundCommandDispatcher` records background WhatsApp message-confirmation requests once before routing to the confirmation UI.
- `MainActivity` external `requestSensitiveActionConfirmation` does not record a duplicate pending event because the dispatcher already did.

### Timeline state and UI

- `ActivityTimelineViewModel` combines ledger events with at most 200 recent Room Skill audit rows, sorts newest-first, exposes `allEvents`, filtered `events`, live `LedgerSummary`, filter selection, one-shot message, and clear-confirmation visibility.
- `refreshSkillActivity` reads Room rows and projects them read-only; no duplicate Room writes are performed.
- `exportJson()` returns the privacy-safe JSON snapshot of current merged events.
- `confirmClearHistory()` clears only the local action ledger and then refreshes Skill rows; Room Skill audit history remains visible. Confirmation requires explicit `requestClearHistory` + `confirmClearHistory`; dismissal leaves the ledger intact.
- `ActivityTimelineScreen` provides:
  - filter chips for All / Actions / Confirmations / Skills,
  - real summary metric tiles,
  - Refresh action,
  - privacy explanation,
  - JSON export via Android `ACTION_SEND` chooser,
  - Clear History flow gated by an `AlertDialog`.
- `JarvisRoutes.ACTIVITY_TIMELINE` added, wired in `MainActivity`; Home recent-activity feed includes timeline events and `VIEW ALL` navigates to the timeline; Module Launcher tile/icon map updated (20 tiles).

### DI

- `AppModule` binds `FileActionLedger` as the `ActionLedger` singleton, injects it into `PhoneAutomationManager`, and registers `ActivityTimelineViewModel`.
- No new libraries or permissions were introduced.

## Files changed (implementation + docs)

Implementation and tests (commit `23cede6`, with follow-up fixes `19a8909`, `3f4aeb3`, `3418d6a`):

- `app/src/main/java/com/jarvisai/assistant/automation/BackgroundCommandDispatcher.kt`
- `app/src/main/java/com/jarvisai/assistant/automation/PhoneAutomationManager.kt`
- `app/src/main/java/com/jarvisai/assistant/data/activity/FileActionLedger.kt` (new)
- `app/src/main/java/com/jarvisai/assistant/di/AppModule.kt`
- `app/src/main/java/com/jarvisai/assistant/domain/activity/ActionLedger.kt` (new)
- `app/src/main/java/com/jarvisai/assistant/navigation/JarvisRoutes.kt`
- `app/src/main/java/com/jarvisai/assistant/presentation/ActivityTimelineViewModel.kt` (new)
- `app/src/main/java/com/jarvisai/assistant/presentation/JarvisViewModels.kt`
- `app/src/main/java/com/jarvisai/assistant/presentation/MainActivity.kt`
- `app/src/main/java/com/jarvisai/assistant/ui/components/JarvisComponents.kt`
- `app/src/main/java/com/jarvisai/assistant/ui/screens/ActivityTimelineScreen.kt` (new)
- `app/src/main/java/com/jarvisai/assistant/ui/screens/CoreScreens.kt`
- `app/src/test/java/com/jarvisai/assistant/ActionLedgerTest.kt` (new)
- `app/src/test/java/com/jarvisai/assistant/ActivityTimelineViewModelRuntimeTest.kt` (new)
- `app/src/test/java/com/jarvisai/assistant/ActivityTimelineWiringTest.kt` (new)
- `app/src/test/java/com/jarvisai/assistant/DashboardDesignPolicyTest.kt`
- `app/src/test/java/com/jarvisai/assistant/DiWiringTest.kt`
- `app/src/test/java/com/jarvisai/assistant/FileActionLedgerTest.kt` (new)
- `app/src/test/java/com/jarvisai/assistant/KoinRuntimeTest.kt`
- `app/src/test/java/com/jarvisai/assistant/PhoneAutomationLedgerRuntimeTest.kt` (new)

Documentation:

- `docs/S11_IMPLEMENTATION_REPORT.md` (this file)
- `docs/ARCHITECTURE.md`
- `docs/FEATURE_IMPLEMENTATION_MATRIX.md`
- `docs/DEVELOPMENT_ROADMAP.md`
- `docs/PROJECT_OVERVIEW.md`

Protected S10.3 and Room database files were confirmed unchanged in the branch diff (`app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/schemas/`, Room entities/DAOs/database, schema provenance, `JarvisDatabaseMigrationTest.kt`, `SkillRoomRegistryTest.kt`, `SkillRegistryMigrationTest.kt`).

## Tests added/updated

New test files:

- `ActionLedgerTest.kt` — 11 pure tests: privacy sentinel absence for payloads, JSON escaping/tampered-line rejection, complete `AssistantIntent` allowlist mapping, pending/confirmed/cancelled mappings, Skill audit projection privacy, filter/summary counts, export validation, injected `skillId`/control-character rejection.
- `FileActionLedgerTest.kt` — 10 tests: persistence/reopen, default 500 cap compaction, custom cap eviction, corrupt/truncated/tampered repair, forged event rejection on write/export, concurrent writers (320 events / 8 threads), clear-only-deletes-ledger with sibling data preserved, clear-on-reopen, write-failure isolation, empty file behavior.
- `ActivityTimelineViewModelRuntimeTest.kt` — 3 Robolectric runtime tests over real Room v3 DB (`JarvisDatabase` with migrations) + real Room `skill_executions` rows + real `FileActionLedger`: merge/sort/filter/summary/export with secret-payload sentinel checks, confirmed clear preserving Room audit rows and deleting only local ledger, persistence across ViewModel/ledger recreation.
- `PhoneAutomationLedgerRuntimeTest.kt` — 5 Robolectric runtime tests over real `PhoneAutomationManager`: execute flashlight/battery records once without duplicates, direct UI controls record once each, pending/cancellation coverage for all four sensitive actions without payload leaks, confirmed executions record safe outcomes, failing ledger never throws or changes action outcomes.
- `ActivityTimelineWiringTest.kt` — 3 source wiring guards for Module Launcher tile/icon, NavHost/Home wiring, and timeline filter/export/clear controls.

Updated tests:

- `DashboardDesignPolicyTest.kt` — launcher tile spec count updated 19 → 20 and Activity Timeline tile contract.
- `DiWiringTest.kt` — +1 test/assertions for ledger binding, manager injection, timeline ViewModel registration.
- `KoinRuntimeTest.kt` — runtime resolution of `ActionLedger`/`FileActionLedger`, `ActivityTimelineViewModel`, and confirmation hooks recording privacy-safe pending/confirmed/cancelled events through `AutomationViewModel` and `ChatViewModel`.

Static suite total grew from 459 to 494 `@Test`s (+32 new tests in new files, +3 in updated existing test files).

## Verification evidence

### GitHub Actions CI (`.github/workflows/android.yml`)

- Failed attempt 1: run `50456188519` — unit-test compile error in new `KoinRuntimeTest` (`AutomationViewModel.runIntent` returns `Unit`, not an outcome). Fixed in `19a8909`.
- Failed attempt 2: run `50456445381` — 493 tests, 1 failure in `ActionLedgerTest` expected action-filter order; production/main code compiled. Fixed test expectation in `3f4aeb3`.
- Passing run before final hardening: run `50456697396` on `3f4aeb3` — `testDebugUnitTest`, `lintDebug`, `assembleDebug` all passed (493 tests, 0 failures, 0 ignored).
- Final passing run: **`50457521030`** on **`3418d6a9eea19bf7d73de71ffc221318b0e066e7`** — `testDebugUnitTest`, `lintDebug`, `assembleDebug`, both uploads and all post steps succeeded.
  - URL: https://github.com/dipongkorray553-crypto/JARVIS-AI-Android/actions/runs/50457521030
  - Unit test report summary: **494 tests, 0 failures, 0 ignored** (duration 11.806s in report HTML).
  - Selected class results: `ActionLedgerTest` 11/0/0, `FileActionLedgerTest` 10/0/0, `ActivityTimelineViewModelRuntimeTest` 3/0/0, `PhoneAutomationLedgerRuntimeTest` 5/0/0, `ActivityTimelineWiringTest` 3/0/0, `KoinRuntimeTest` 7/0/0, `DiWiringTest` 4/0/0, `DashboardDesignPolicyTest` 5/0/0.
  - S10.3 migration tests still pass in final CI: `JarvisDatabaseMigrationTest` 4/0/0, `SkillRegistryMigrationTest` 5/0/0.
  - Artifacts:
    - `jarvis-ai-debug-apk` — artifact ID `17296519866` (92,571,445 bytes)
    - `jarvis-ai-test-reports` — artifact ID `17296589594` (91,586 bytes)

### Status classification

- **VERIFIED (CI):** Kotlin main + unit-test compilation, full JVM/Robolectric unit test suite (494 tests, 0 failures, 0 ignored), Android Lint (`lintDebug`), debug APK assembly (`assembleDebug`), S10.3 migration tests, ledger/privacy/concurrency/corruption/clear runtime tests, manager confirmation-hook tests, Room audit preservation tests.
- **CODE-REVIEWED:** Diff review of all changed files, allowlist/privacy contract (no raw payload fields; forged events rejected on write/export/load), bounded 500-event compaction, single-worker serialization, non-blocking failure isolation, clear-only-ledger semantics, navigation/launcher wiring, S10.3-protected files unchanged.
- **NOT TESTED:** No physical Android device, including any Moto G96 5G, was available or used. Hardware volume/brightness/torch/battery/call/SMS/WhatsApp behavior, real Android `ACTION_SEND` chooser UI, Compose interaction on-device, process-death/kill persistence, and OEM-specific background/overlay behavior were not exercised on a device. No claim of device verification is made.
