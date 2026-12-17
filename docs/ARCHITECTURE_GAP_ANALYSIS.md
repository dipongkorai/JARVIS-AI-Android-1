# Architecture Gap Analysis — JARVIS AI Ultimate Evolution

Scope: the gaps found in the audit (`docs/COMPLETE_REPOSITORY_AUDIT.md`, `docs/FEATURE_IMPLEMENTATION_MATRIX.md`) that block the Ultimate Evolution requirements. Existing working features are preserved; no production code was modified during this analysis.

Legend: **PRESENT** = already implemented (file refs), **PARTIAL** = bounded implementation, **GAP** = missing, **NEEDS** = missing and would require new design.

## A. Self-Owned Cognitive Brain (Phase 2 target modules)

| # | Required module | Current state | Gap | Needed design (direction) |
|---|---|---|---|---|
| 1 | Reasoning Engine | GAP | No reasoning layer; `CognitiveBrain` only routes. | Pure Kotlin `domain/reasoning` package: goal → decomposition into sub-goals with ordered steps; no model calls; testable with fixed rule sets; language-agnostic (localized later via existing prompt layers). |
| 2 | Decision Engine | PARTIAL | Only rule-based single-pass router. | Keep as the policy core; add explicit decision records (inputs, options, chosen option, rationale) and a pluggable policy interface so the self-owned engines can be composed. |
| 3 | Context Awareness Engine | PARTIAL | Camera cues + stored conversations/notes/memory facts. | Formal context snapshot (recent messages, active screen, memory facts, vision cues, service states) with deterministic summarizer and language-aware phrasing; must reuse `AssistantLanguage` and never infer emotions. |
| 4 | Working Memory | GAP | Only the current conversation stream. | In-memory short-term buffer (max N recent items, cap size, clear on inactivity), pure Kotlin, exposed via a `WorkingMemory` API; no persistence required. |
| 5 | Long-Term Memory | PARTIAL | Room `MemoryFactEntity` + `MemoryDao` + `ProductivityRepository`. | Add typed memory records (user facts/preferences, with source, timestamp, confidence, expiry, user approval) and deterministic retrieval (recency, project, keywords); keep API keys out. |
| 6 | Episodic Memory | GAP | None. | New Room entity/DAO for episodes (timestamped events), append/retrieve/list; user-visible inspection and deletion controls. |
| 7 | Knowledge Graph | GAP | None. | Simple directed graph (node id, label, type; edge source/target/type) persisted in Room; query by node/keyword; at minimum supports "related items" for memory facts and notes. |
| 8 | Planning Engine | PARTIAL | `IntentParser.parseSequence` (ordered, max 5 steps). | General plan model: steps with dependencies, max-step limit, timeout/idempotency rules, cancellation; integrated with `BackgroundCommandDispatcher` for local commands. |
| 9 | Personality Engine | PARTIAL | `Personalization`/`ProfessionalVoice` prompt modifiers. | Formal profile (name, addressing style, response length policy, tone policy) stored via `PersonalizationStore`; adapt only from user settings/feedback. |
| 10 | Emotional Context Engine | PARTIAL | Explicit honesty disclaimers in vision paths; prompt rules. | Produce an "emotional context" descriptor from user feedback only (opt-in), never claim real emotions; language-aware phrasing. |
| 11 | Self-Reflection Engine | GAP | None. | Compare recorded action outcomes vs expected results; produce factual statements; require verification before claims. |
| 12 | Controlled Self-Correction | GAP | None. | On tool failure: report failure, optionally retry with corrected inputs (idempotent, bounded), then re-verify; never auto-correct sensitive actions without confirmation. |
| 13 | Tool Execution Engine | PARTIAL | `PhoneAutomationManager` + allowlisted `AssistantIntent`s. | Generic tool registry with typed results (`succeeded`, `failed`, `needs confirmation`, `unsupported`); each adapter returns observed result; sensitive tools gated. |
| 14 | Action Verification Engine | GAP | Outcomes reported (`AutomationOutcome`); no post-action state verification. | After executing a tool, verify observable state (e.g., volume changed, app opened, note saved) via the existing state APIs; record verification result; require confirmation for sensitive actions. |

## B. Hybrid AI Engine gaps (beyond Phase 2 scope, tracked for later phases)

| Capability | Current | Gap | Direction |
|---|---|---|---|
| Gemini | MISSING | No Gemini client/model entries. | Add `GeminiProviderConfig` + OpenAI-compatible or native client; opt-in key; no forced fallback. |
| Hugging Face models | MISSING | No HF models/clients. | Evaluate optional local models later (APK size, RAM, license); no claim without evaluation. |
| Automatic provider fallback | MISSING | Same-provider retry only. | Deterministic fallback order using only configured providers; never fallback after partial streamed output; explicit consent setting. |
| Model health monitoring | MISSING | No health tracking; `/models` discovery user-triggered. | Health check (auth/rate-limit/server/timeout/cancel) + status surfaced in UI; telemetry without prompt/secret logging. |

## C. Advanced Vision gaps

| Capability | Current | Gap | Direction |
|---|---|---|---|
| Object recognition | MISSING | None (documented). | Later phase: on-device ML Kit object detection (model size/license constraints); optional AI vision provider when online; honest limitation until then. |
| Scene understanding | PARTIAL | Cue summaries only. | Model-based scene description later; bounded by on-device model availability. |
| Hand gesture recognition | MISSING | None. | MediaPipe hands (if license/size constraints allow) or omit; never claim without model. |
| Live visual question answering (VQA) | PARTIAL | Scripted answer paths. | Optional VQA model/provider; offline answer limited to visible text/cues. |
| Vision HUD extras (scan animation, focus indicator, object frames) | PARTIAL | Face boxes only. | Design-system motion tokens; states tied to real camera events. |

## D. Advanced Voice gaps

| Capability | Current | Gap | Direction |
|---|---|---|---|
| Real VAD | PARTIAL | RMS only. | Optional VAD model/config; keep honest offline status. |
| Interruptible speech | MISSING | Only stop/mute. | Add utterance interruption API if platform support exists; otherwise document limitation. |
| Offline STT model | MISSING | Depends on device. | Evaluate bundled offline STT (Bengali quality, license, APK size) in a later phase. |

## E. Missing features (from the 18-feature list)

| # | Feature | Current | Gap | Direction |
|---|---|---|---|---|
| 6 | Security Agent | MISSING | None. | New agent module with explicit capability boundaries; no data access beyond user-approved. |
| 9 | Visual Memory | MISSING | None. | Only if a visual memory model is evaluated and user-approved. |
| 11 | Daily Intelligence Briefing | MISSING | None. | Rule-based briefing from stored data (notes, reminders, memory facts); no model claim. |
| 13 | Project Workspace | MISSING | None. | Later phase; user-approved project scope. |
| 18 | Action Timeline and Audit History | MISSING | Conversation history exists. | Append-only action/tool execution/verification log (local, user-visible, deletable). |
| Data export | PARTIAL | Deletion exists; export missing. | Backup/export of Room data (user-initiated). |

## F. Design-system and dashboard gaps (for later phases)

| Item | Current | Gap | Direction |
|---|---|---|---|
| Design system tokens (typography scale, spacing, motion, radii) | PARTIAL | Tokens scattered in `Theme.kt` and components. | Single token file consumed by all Compose components. |
| Interface transition framework | PARTIAL | `animateContentSize` only. | Shared transition spec; state-driven transitions. |
| Agent activity visualization | MISSING | None. | Real agent/task state from buses. |
| Dashboard greeting / active agent display / recent activity feed | PARTIAL | Tiles and live card exist; missing greeting, active agent element, chronological activity. | Derive from real state; no fake data. |

## Cross-cutting risks

1. **Scope creep**: each new module must remain pure Kotlin where possible (JVM-testable) with thin Android adapters; no placeholder classes.
2. **Honesty**: never claim capabilities that are not implemented (offline model, object recognition, emotion inference, consciousness).
3. **Security**: sensitive tools/actions keep confirmation gates; API keys stay in Android Keystore; camera frames remain transient.
4. **Backward compatibility**: preserve all existing routes, screens, tests; integrate with `CognitiveBrain` rather than replacing it.
