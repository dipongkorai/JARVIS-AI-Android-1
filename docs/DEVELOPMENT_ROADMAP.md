# JARVIS AI — Implementation Roadmap

This roadmap is based on the source tree reviewed on 2026-12-17. It distinguishes existing behavior from planned work; roadmap entries are not claims that those features already exist.

## Current implementation audit

| System | Current state | Gap to the master directive |
|---|---|---|
| Android app foundation | Kotlin, Compose, MVVM, Koin, Room, DataStore and Android Keystore modules are in use. | Backend is not a separately deployed service; the Android app calls providers directly. |
| Local command handling | `IntentParser`, allowlisted command chains, Android automation and sensitive-action confirmation exist. | The parser covers explicit phrases only; no general on-device semantic model or task planner. |
| Cognitive routing | `CognitiveBrain` now routes recognized intents locally, research requests to web lookup, online chat to the configured provider, and unknown offline requests to a localized message. | Planning, tool selection, verification and correction are not yet a general agent loop. |
| AI providers | Seven OpenAI-compatible providers, per-provider encrypted keys, model settings, streaming and retries exist. | S12.1–S12.5 add pre-token failover to explicitly configured providers only (never after the first token), bounded provider health cooldowns, and separate failure classification (401/429/5xx/timeout/connection/cancellation). |
| Agents | Research, Developer, Personal and Document prompt modes are selectable in chat. | Modes share one model/provider and are prompts, not isolated workers. Security and Device specialist modes are not present. |
| Memory | Room stores conversations, notes, reminders and user-authored toggleable facts; selected facts can enter prompts. | S12.3 adds the shared eligibility gate (user-approved, enabled, non-expired) for cloud, Termux and offline retrieval, real turn counting, outcome recording and read-only conversation history restore. |
| Emotional intelligence | The system prompt requests warm, considerate replies and avoids claiming consciousness. | No explicit user-controlled emotion signals, feedback loop or tested adaptation policy. No emotion inference from camera/microphone. |
| Voice | Android speech recognition, wake-word/follow-up foreground service and measured multilingual TTS routing exist. | Offline speech recognition depends on the device recognition service and downloaded language pack; no bundled offline speech model. |
| Proactive tasks | Notes, reminders, alarms, background notifications and command progress exist. | No general task monitor, recurring routines, calendar integration or proactive suggestion policy. |
| Action verification | Automation returns outcomes and the app reports these; sensitive actions require confirmation. | No general post-action state verification or self-correction workflow across all tools. |
| Privacy and security | Encrypted API keys, user-managed memory, permission dashboard, confirmation gates and the S11 local Action Timeline privacy ledger exist (fixed allowlisted labels/outcomes only; no prompts, messages, numbers, contacts, notes, queries or keys). | Live provider/web/microphone ledger events, per-agent data policy, full backup/retention controls and formal threat model remain open. |

## Delivery phases

### Phase 1 — Reliable local brain and safety foundation

**Status: first slice implemented in this change.** `CognitiveBrain` is a pure routing module. It keeps allowlisted device commands local, gates research/provider paths on Android's validated internet state, and returns an honest Bengali, Hindi or English offline response for cloud-required requests. Four JVM tests cover these routing choices.

Remaining in this phase:
- move command-chain validation and confirmation requirements behind a testable action-policy interface;
- add typed execution results (`succeeded`, `failed`, `needs confirmation`, `unsupported`) and require each action adapter to return the observed result;
- add cancellation/timeout and idempotency rules to every long-running local action.

**Acceptance:** airplane-mode tests prove local notes/device commands still work, cloud-only requests do not start network calls, and no sensitive action executes without confirmation.

### Phase 2 — Unified, consent-aware memory

- define typed memory records for working context, user facts/preferences, episodes and projects with source, timestamp, confidence, expiry and user approval;
- retain Room as the storage layer and provide schema migrations; keep API keys in Android Keystore, never in memory tables;
- build deterministic retrieval first (recency, project, keywords), then evaluate optional local semantic indexing;
- add inspect, edit, forget, export and retention controls; require confirmation before turning a conversation inference into a durable personal fact.

**Acceptance:** tests cover retrieval ranking, disabled-memory exclusion, expiry, edits/deletion and migrations; the UI tells the user which memory facts will be sent with a provider request.

### Phase 3 — Provider router and offline capability

- add provider health/error classification and deterministic fallback order using only provider keys configured by the user;
- add a default-off, clearly explained consent setting before sending the same conversation to a different vendor; never fallback after partial streamed output;
- add budget/rate-limit policies, provider/model telemetry without prompt or secret logging, and an explicit retry/cancel state;
- evaluate optional bundled/on-device speech recognition and small local language models against APK size, RAM, latency, Bengali quality and license constraints before selecting dependencies.

**Acceptance:** mock-server tests cover authentication, rate-limit, server, timeout, cancellation and no-fallback-after-first-token cases. Airplane mode invokes no cloud provider and clearly identifies unavailable capabilities.

### Phase 4 — Agent modules and bounded planning

- define a shared `Agent` contract with typed input/output, capabilities, data-access scope and timeout;
- implement Research, Developer, Personal, Document, Security and Device agents as separate modules; retain current four UI modes during migration;
- let the Cognitive Brain produce a bounded plan from allowlisted tools, request confirmation for consequential actions, and record the plan/result;
- keep model output as untrusted data; only typed app-owned tool calls can reach Android adapters.

**Acceptance:** deterministic orchestration tests prove capability boundaries, max-step limits, cancellation and confirmation behavior. Device actions remain impossible from free-form model text.

### Phase 5 — Memory-aware emotional and proactive assistance

- add optional user-provided feedback controls and explicit preference learning; make every learned preference visible, editable and reversible;
- adapt tone only from direct user preference or explicit feedback; do not infer sensitive emotional/health traits or claim genuine feelings;
- connect reminders and user-enabled routines to a rule-based scheduler with quiet hours, notification controls and explainable triggers;
- implement self-reflection as factual result comparison against tool output, not private chain-of-thought exposure or unsupported claims of self-awareness.

**Acceptance:** tests establish quiet hours, opt-out, duplicate-notification suppression, feedback rollback and truthful action status.

## S12 status (2026-12-19)

S12.1–S12.5 are implemented on branch `s12-complete-intelligence`: provider routing policy, health monitor and pre-token failover; stop-generation control, bounded streaming timeouts and partial-response recovery; the shared cognitive orchestrator with conversation recovery and shared memory eligibility; Bengali-aware language handling for chat, speech and diagnostics; online TTS endpoint validation via `EndpointSecurity`; plus end-to-end integration tests for the complete provider streaming path, pre-token failover and Termux offline loopback. S11 behavior (privacy ledger, Skills Center, secure execution) is preserved. See `docs/S12_IMPLEMENTATION_REPORT.md`.

## S12.6 corrective hardening (2026-12-19)

S12.6 (branch `s12.6-provider-corrective-hardening`) corrects three review findings: provider failover is now explicit-consent-gated (privacy-safe `DISABLED` default; `LOCAL_ONLY`; `CONSENTED_CLOUD_FAILOVER`), assistant messages record the actual responding provider (not configured active provider), and cross-provider failover is restricted to explicitly retryable failures (408/429/5xx/timeout/connection) before the first token. See `docs/S12.6_CORRECTIVE_REPORT.md`.

### Phase 6 — Privacy, observability and release readiness

- extend the implemented local action/confirmation/Skill-audit ledger to provider, web and microphone events, excluding raw credentials and defaulting to minimal content retention (S11 covers real device actions, sensitive confirmations and merged read-only Skill audit rows only);
- document a threat model, permissions, data flows, retention and recovery; extend existing data export (memory JSON, S11 timeline JSON) and confirmed deletion beyond the current S11 local-ledger clear;
- add integration tests for Android permissions, service recovery and action confirmation, then device tests across supported Android versions and Bengali/English speech configurations;
- publish setup/build instructions and release only after CI and real-device acceptance pass.

**Acceptance:** CI passes unit, lint and build checks; release checklist verifies permission denial, offline mode, provider errors, sensitive actions, data deletion and voice-service lifecycle on devices.

## Architecture direction

Preserve the existing Kotlin/Compose/Room/Keystore stack. Keep Android UI and adapters in `presentation/`, `ui/`, `automation/`, `services/` and `voice/`; move policy and orchestration into pure `domain/brain/`, `domain/agents/` and `domain/memory/` packages as they are implemented; keep provider clients in `network/` and provider selection policy separate from transport. A remote backend is optional and should be introduced only for a concrete sync or compute requirement with an explicit privacy design.

## Verification performed for Phase 1

The current change adds unit tests for local command routing, offline responses, Research routing and specialist provider routing. See CI result for this commit before treating the phase as verified. Device-level offline speech support is not claimed: it varies by Android speech service and installed language packs.
