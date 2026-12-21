# JARVIS ↔ Sonic Integration Plan (Independent, Evidence-Based)

## Inputs
- Sonic APK static analysis (`SONIC_APK_STATIC_ANALYSIS.md`)
- JARVIS current code/CI state (HEAD `d0a2b95` at analysis time; command-routing patch applied/pushed)

## Mapping

| Sonic-observed capability | JARVIS current state | Safe integration decision | Status |
|---|---|---|---|
| Structured action dispatch (`sonic_action`) with local confirmation/follow-up | JARVIS has `IntentParser`, `PhoneAutomationManager`, `DeviceActionPolicy`, `BackgroundCommandDispatcher`; no full OpenRouter tool-call executor | Keep deterministic local router for common commands; design OpenRouter tool schema layer mapped to existing validated intents only | PARTIAL |
| Wake-word variants / background voice service | `VoiceWakeWordService`, `MicOwner`, `VoiceSessionCoordinator`, state bus exist | Preserve; device-verify on Moto G96/Android 16; add OEM/battery diagnostics | IMPLEMENTED BUT NOT DEVICE-VERIFIED |
| Explicit unknown-command feedback | Previously could be silent in some paths | Implemented clear fallback in `BackgroundCommandDispatcher` + parser robustness | IMPLEMENTED AND CI-TESTED |
| Natural Bengali/mixed command phrases | Limited patterns | Expanded parser + tests (patch applied) | IMPLEMENTED AND CI-TESTED |
| Safe app launch / disambiguation | Label search could be ambiguous | Deterministic package/system intent + ambiguity error | IMPLEMENTED AND CI-TESTED |
| Screen OCR/vision pipeline | JARVIS has screen capture/OCR/ScreenContext/Replanner | Keep existing; no MediaPipe binary import now | PARTIAL |
| Camera capture | Vision camera exists; DI crash fixed earlier | Keep; device-verify preview/lifecycle | IMPLEMENTED BUT NOT DEVICE-VERIFIED |
| Gemini Live-style session control | JARVIS uses OpenRouter/LLM providers; no Gemini Live session | Do not fake; evaluate provider capability behind existing abstraction | NOT IMPLEMENTED |

## Implemented in this run (real code)
- Applied command-routing update (ZIP-verified, patch-equivalent): natural Bengali/translit command parsing, safer app launch, clearer unknown-command response, tests.
- CI run `50772750841` success; APK artifact `17426390736` (SHA256 `cfbd9bd3053aaf8b68eab68097fd1ac932d1770d80ef7b4ec0fb3e0807322fe5`).

## Next Safe Steps
1. Add OpenRouter tool schema/capability gate mapping to existing `AssistantIntent`/`DeviceActionPolicy` (no direct privileged execution).
2. Device-verify mic foreground service, wake word, camera preview, accessibility on Moto G96/Android 16.
3. Add metrics/log-safe diagnostics for command parse -> action result -> TTS outcome.
