# Ultimate Evolution Execution Plan

Dependency-aware plan for the JARVIS AI Ultimate Evolution. Derived from the audit (`docs/COMPLETE_REPOSITORY_AUDIT.md`, `docs/FEATURE_IMPLEMENTATION_MATRIX.md`, `docs/ARCHITECTURE_GAP_ANALYSIS.md`). Phases are ordered; a phase may start only when its dependencies are complete or explicitly deferred with an honest limitation note.

## Phase 0 — Audit and baseline (DONE)

- Complete repository audit and this documentation set.
- Baseline CI: unit tests (34 JVM), lint, Debug APK build (GitHub Actions run `50008152746` green).
- No production code changed during the audit.

## Phase 1 — Reliable local brain and safety foundation (mostly DONE)

- Pure `CognitiveBrain` routing (local actions / research / provider / localized offline reply) is implemented.
- Remaining known gaps (tracked in `docs/ARCHITECTURE_GAP_ANALYSIS.md`): generic tool execution/verification engine, typed action results, planning model with timeouts/idempotency.

## Phase 2 — Self-Owned Cognitive Brain (DONE)

Modules to implement (all in a new pure-Kotlin `domain/brain` package, thin Android adapters only, JVM unit tests for every core module):

1. Reasoning Engine — goal → ordered sub-goal steps (pure Kotlin).
2. Decision Engine — explicit decision records (inputs, options, choice, rationale) composed with the existing `CognitiveBrain` router.
3. Context Awareness Engine — formal context snapshot (recent messages, memory facts, vision cues, service states) with deterministic, language-aware summaries.
4. Working Memory — in-memory short-term buffer (cap, clear on inactivity).
5. Long-Term Memory — typed memory records (user facts/preferences) with retrieval ranking (recency, project, keywords), expiry, user approval; extend existing Room `MemoryFactEntity`/`MemoryDao`.
6. Episodic Memory — new Room entity/DAO for timestamped episodes; inspection and deletion controls.
7. Knowledge Graph — simple directed graph persisted in Room; query by node/keyword.
8. Planning Engine — plan model with dependencies, max-step limit, timeout/idempotency rules; integrate with `BackgroundCommandDispatcher` for local commands.
9. Personality Engine — formal profile (name, addressing style, response length policy, tone policy) stored via `PersonalizationStore`.
10. Emotional Context Engine — opt-in user feedback only; never claim real emotions.
11. Self-Reflection Engine — compare recorded action outcomes vs expected; factual statements only.
12. Controlled Self-Correction — on tool failure: report, bounded retry with corrected inputs (idempotent), re-verify.
13. Tool Execution Engine — generic tool registry with typed results (`succeeded`, `failed`, `needs confirmation`, `unsupported`); keep `AssistantIntent` allowlist and sensitive-action confirmation gates.
14. Action Verification Engine — verify observable state after tool execution; record verification result.

Acceptance for Phase 2:
- Unit tests for every new core module (offline operation, memory persistence, reasoning decisions, tool verification).
- Existing tests keep passing (34 JVM tests + new ones).
- Android lint and Debug APK build (CI).
- Docs updated: `docs/COGNITIVE_BRAIN_ARCHITECTURE.md`, `docs/PHASE_2_IMPLEMENTATION_REPORT.md`.
- Commit message: `feat(core): implement self-owned cognitive brain`.

## Phase 3 — Advanced memory and personality (DONE)

- Typed memory records with source, timestamp, confidence, expiry, user approval.
- Retrieval ranking (recency, project, keywords); disabled-memory exclusion; expiry handling.
- Inspect, edit, forget, export and retention controls; confirm before turning a conversation inference into a durable personal fact.
- Personality profiles: explicit user-controlled emotion/tone preferences; adaptation only from direct user preference or explicit feedback.

Implementation report: `docs/PHASE_3_IMPLEMENTATION_REPORT.md`; plan: `docs/PHASE_3_IMPLEMENTATION_PLAN.md`.
Implemented in commits `d13a7ad`, `359e068`, `e3f7c66` (plus documentation commit). Verified in CI run
`50028020738`: JVM unit tests (108 tests, 28 files, 0 failed), Android Lint, Debug APK build.

## Phase 4 — Camera Vision and voice (remaining sub-capabilities)

- Object recognition: on-device ML Kit object detection (evaluate model size/license first) or optional AI vision provider when online; honest limitation until then.
- Scene understanding: model-based scene description when available.
- Hand gesture recognition: evaluate MediaPipe hands (license/size constraints) or document omission.
- Real VAD: evaluate optional VAD model; keep honest offline status.
- Interruptible speech: add utterance interruption API only if platform support exists; otherwise document limitation.
- Bengali offline STT: evaluate bundled offline STT (quality, license, APK size) in a later phase.

## Phase 5 — Multi-agent and automation

- Define a shared `Agent` contract with typed input/output, capabilities, data-access scope, timeout.
- Implement Research, Developer, Personal, Document, Security and Device agents as separate modules; keep current prompt modes during migration.
- Bounded planning with confirmation for consequential actions; record plan/result.
- Task Automation with approval: per-step progress, confirmation gating (already partially present), extend to new agents.

## Phase 6 — Complete UI/UX and animation redesign

- Formal design-system token file (typography scale, spacing, motion, radii) consumed by all Compose components.
- Interface transition framework (state-driven page transitions, micro-interactions, loading/error states).
- Vision HUD: scanning animation, camera focus indicators, object detection frames (when object recognition lands).
- Agent Activity Visualization: active agent indicators, multi-agent communication visualization, task execution timeline.
- New Dashboard: greeting (time-of-day/personalized from real state), active agent display, recent activity feed (derived from real events only).

## Phase 7 — Performance, security and offline testing

- Device profiling on Moto G96 5G / Android 16 / 120Hz (frame time, thermal, battery); low-power mode already exists and must be kept.
- Data export (backup/restore of Room data) in addition to deletion controls.
- Privacy event ledger (provider, web, microphone, memory and action events) excluding raw credentials; threat model documentation.
- Integration tests for permissions, service recovery, action confirmation; real-device acceptance pass.

## Phase 8 — Final APK build and release preparation

- Release build verification (minify, shrinkResources already enabled in release config).
- Publish setup/build instructions; release only after CI and real-device acceptance pass.
