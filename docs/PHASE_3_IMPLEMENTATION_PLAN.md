# Phase 3 Implementation Plan — Advanced Memory and Personality

Source objectives: `docs/ULTIMATE_EVOLUTION_EXECUTION_PLAN.md` → "Phase 3 — Advanced memory and personality".

Phase 3 scope (exact):
1. Typed memory records with source, timestamp, confidence, expiry, user approval.
2. Retrieval ranking (recency, project, keywords); disabled-memory exclusion; expiry handling.
3. Inspect, edit, forget, export and retention controls; confirm before turning a conversation inference
   into a durable personal fact.
4. Personality profiles: explicit user-controlled emotion/tone preferences; adaptation only from direct
   user preference or explicit feedback.

Out of scope: Phase 4+ (camera/voice models, multi-agent, UI redesign, release signing).

## Existing state checked before coding

- Pure-Kotlin brain package `com.jarvisai.assistant.domain.brain` (Phase 2): `MemoryFact(id, text, source,
  timestamp, approved)` and `InMemoryLongTermMemory` (no ranking/expiry/update/export), `PersonalityProfile(
  name, responseLengthPolicy, tone)` + `PersonalityEngine`.
- Room `memory_facts` table (`MemoryFactEntity(id, factKey, factValue, enabled, updatedAt)`) + `MemoryDao`
  + `ProductivityRepository` + `UserMemorySettingsScreen` (add/toggle/delete only).
- `ChatRepository.buildSystemPrompt` injects enabled facts unranked, no expiry/approval filter, no personality
  instruction. `PersonalizationStore` stores only preferred name + address toggle (Keystore vault).
- `AppSettingsStore` has `memoryEnabled` but no retention control.

## Implementation plan

### A. Domain (pure Kotlin, JVM-testable)
1. `LongTermMemory.kt`
   - Extend `MemoryFact` with defaulted fields: `confidence`, `expiresAt`, `project`, `keywords`, `enabled`
     (existing constructors stay source-compatible).
   - Add `MemoryQuery`, `MemoryRetrieval` (keyword extraction, active-fact filter, deterministic scoring:
     keyword overlap + project boost + recency decay + confidence), `MemoryRetention` (retention days →
     expiry, expiry check), `MemoryExport` (JSON with escaping).
   - Extend `LongTermMemory` with default methods (`updateFact`, `setApproval`, `setEnabled`, `clear`,
     `getActiveApprovedFacts`, `search`, `forgetExpired`, `exportJson`) and implement them in
     `InMemoryLongTermMemory`; keep `addFact`/`getApprovedFacts`/`deleteFact` behavior.
2. New `MemoryInferenceEngine.kt`
   - Conservative rule-based extraction of explicitly stated personal facts from a user message
     (English/Bengali/Hindi: name, explicit preference, location, profession).
   - Returns `MemoryCandidate`s only; never persists. Callers must ask the user before saving.
3. `PersonalityEngine.kt`
   - Extend `PersonalityProfile` with defaulted `emotionTonePreference` and `languageCode`.
   - Add normalization, `defaultProfile()`, `applyExplicitPreference()` (only explicit user choices change
     fields; null/invalid values are ignored), and language-aware honest `instruction()` that states the
     preference is a style preference and never claims real emotions/consciousness.

### B. Persistence and repository integration
4. `Entities.kt` / `Daos.kt` / `JarvisDatabase.kt`
   - Add `source`, `confidence`, `expiresAt`, `project`, `approved` columns to `MemoryFactEntity`.
   - Add DAO queries `getAllFacts`, `deleteAll`, `deleteExpired`.
   - Bump Room version 1→2 with explicit `MIGRATION_1_2` (`ALTER TABLE memory_facts ...`, existing rows get
     `source='manual'`, `confidence=1.0`, `approved=1`).
5. `AppSettingsStore.kt`
   - Add `memoryRetentionDays` (0 = keep forever) setting + setter.
6. `JarvisRepositories.kt`
   - `ProductivityRepository`: save with source/confidence/expiry/project, update fact, forget all, purge
     expired, JSON export (all facts), map entity ↔ domain.
   - `ChatRepository`: ranked, active-only (approved + enabled + non-expired) memory context for the prompt
     via `MemoryRetrieval`; add `PersonalityEngine.instruction(...)` to the system prompt.
7. `PersonalizationStore.kt`
   - Store personality preferences (`responseLengthPolicy`, `tone`, `emotionTonePreference`) in the existing
     Keystore vault, exposed as `StateFlow<PersonalityProfile>`; only explicit setters mutate them.

### C. ViewModels, UI, CognitiveBrain
8. `CognitiveBrain.kt`: expose `memoryInferenceEngine`, `memoryRetrieval`, `memoryRetention`, `memoryExport`
   (additive; existing API untouched).
9. `ChatViewModel` + `ChatScreen`: after a user message, run `MemoryInferenceEngine`; show a confirmation
   dialog ("Save to long-term memory?") with Save/Dismiss; only Save persists (source = conversation
   inference, approved = true, retention applied). Dismiss persists nothing.
10. `SettingsViewModel` + `PersonalizationSettingsScreen`: explicit controls for tone, response length and
    emotion/tone preference (no automatic adaptation), with honesty copy.
11. `ProductivityViewModel` + `UserMemorySettingsScreen`: inspect (source/confidence/expiry), edit, delete,
    delete-all with confirmation, purge expired, export via Android share sheet, retention control, optional
    project field on add/edit; retention applied to new facts.

### D. Tests (JVM unit tests)
12. Extend `LongTermMemoryTest` (ranking: keywords/project/recency; disabled/unapproved/expired exclusion;
    update/clear/forgetExpired; export JSON escaping; retention expiry).
13. New `MemoryInferenceEngineTest` (English/Bengali/Hindi name & preference, location, negative cases).
14. Extend `PersonalityEngineTest` (explicit preference updates, invalid ignored, honest/language-aware
    instruction, defaults).
15. Add Phase 3 CognitiveBrain exposure test.

### E. Documentation and verification
16. Update `docs/COGNITIVE_BRAIN_ARCHITECTURE.md`; create `docs/PHASE_3_IMPLEMENTATION_REPORT.md`
    (features, tests, verification/CI evidence, limitations); mark Phase 3 in
    `docs/ULTIMATE_EVOLUTION_EXECUTION_PLAN.md`.
17. Push to `main`; CI must pass unit tests, Android Lint, Debug APK build. Fix confirmed failures before
    completion. Record commit hash, CI run URL and APK artifact.
