# Cognitive Brain Architecture (Phase 2)

JARVIS AI now exposes a self-owned cognitive brain surface on top of the existing pure routing core in
`com.jarvisai.assistant.domain.CognitiveBrain`. The existing `CognitiveBrain` is preserved (backward compatible);
it now holds references to the new self-owned engines instead of duplicating them.

New package: `com.jarvisai.assistant.domain.brain` (pure Kotlin, JVM-testable, no Android dependencies).

## Modules

| Module | Type | Responsibility |
|---|---|---|
| `ReasoningEngine` | object | Decomposes a goal into bounded explicit steps (separators: comma, semicolon, "and", "then"). |
| `DecisionEngine` | object | Picks the highest-scoring option for a `ContextSnapshot`. |
| `ContextAwarenessEngine` | object | Builds a `ContextSnapshot` (facts, recent messages, vision cues, active screen) and a deterministic summary. |
| `WorkingMemory` | class | Bounded short-term buffer (default capacity 50). |
| `LongTermMemory` | interface + `InMemoryLongTermMemory` | Stores user-approved `MemoryFact`s; only approved facts are returned; delete supported. |
| `EpisodicMemory` | interface + `InMemoryEpisodicMemory` | Stores timestamped `Episode` records; list and delete supported. |
| `KnowledgeGraph` | class | Directed graph over string ids; add node/edge (edges require known endpoints), find by label, list edges touching a node. |
| `PlanningEngine` | class | Builds a bounded `ExecutionPlan` from a goal; `canExecute` verifies that step dependencies point at earlier steps. |
| `PersonalityEngine` | object | Persona profile → max response length and an instruction string. |
| `EmotionalContextEngine` | object | Derives an `EmotionalContext` only from explicit user feedback; never infers emotions. |
| `SelfReflectionEngine` | object | Compares expected vs observed and produces a factual `ReflectionRecord`. |
| `ControlledSelfCorrection` | object | Given a failed input and candidate retries, proposes a corrected retry. |
| `ToolExecutionEngine` | class | Executes `Tool`s and returns a typed `ToolResult` (`Succeeded`, `Failed`, `NeedsConfirmation`, `Unsupported`). |
| `ActionVerificationEngine` | class | Verifies an `ActionExecution` with an `ActionVerifier` (default: only `Succeeded` results pass). |

## Integration with the existing CognitiveBrain

`com.jarvisai.assistant.domain.CognitiveBrain` now exposes the engines as members (see `CognitiveBrain.kt`):
`reasoningEngine`, `decisionEngine`, `contextEngine`, `workingMemory`, `longTermMemory`, `episodicMemory`,
`knowledgeGraph`, `planningEngine`, `personalityEngine`, `emotionalContextEngine`, `selfReflectionEngine`,
`controlledSelfCorrection`, `toolExecutionEngine`, `actionVerificationEngine`.

Existing routing (`CognitiveBrain.plan`, `respondToVision`, `answerVisionQuestion`) is unchanged; the new engines
are additive and do not replace the existing pure routing, intent allowlist, or cloud-provider paths.

## Honesty rules

- Emotional context is derived only from explicit user feedback (`EmotionalContextEngine.fromFeedback`).
- Self-reflection statements are factual comparisons; they do not claim self-awareness.
- Tool results are typed; only `Succeeded` passes action verification by default.
