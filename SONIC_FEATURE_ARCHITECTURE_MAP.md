# SONIC Feature / Architecture Map (Observed vs Inferred)

## Evidence Legend
- **Observed**: directly visible from APK static strings/resources/structure.
- **Inferred**: technical interpretation; not confirmed by runtime/device test.

| Area | Evidence | Type | Notes |
|---|---|---|---|
| Package/app entry | `com.project.sonic`, `MainActivity`, `SonicApplication` | Observed | Android app with Hilt DI. |
| Always-on/background voice | `SonicVoiceService`, `SonicService`, notification/tile services | Observed | Service-based voice architecture; exact FGS/runtime behavior not device-verified. |
| Wake word / assistant invocation | `hey sonic`/sonic variants regexes, `ACTIVATE_LIVE`, `FROM_ENABLED_WAKE` | Observed | Wake phrase variants + explicit activation intents. |
| Voice interaction services | `SonicRecognitionService/VoiceInteractionService/VoiceSessionService` | Observed | Android voice-interaction role/service integration likely present. |
| Live conversational AI | `GeminiLiveSession`, `LiveConversationControl`, `LiveConnectivityHandoff` | Observed | Gemini Live-style session/control names; provider/protocol details inferred only. |
| Structured action execution | `sonic_action` strings, `meta.shutdown`, `meta.cancel`, `youtube.subscribe` | Observed | Model/tool output routed through named action channel; local app owns confirmations/follow-ups. |
| Confirmation/follow-up handling | strings about pending interaction, confirmation, missing details | Observed | Pending-action/slot-follow-up pattern. |
| Camera | `CaptureActivity` | Observed | Camera capture UI exists; pipeline unknown. |
| Screen/OCR/vision | `ScreenOcrCalculator`, `screen_detection_*`, ML Kit text-recognition properties, MediaPipe graph service strings | Observed | On-device screen/text detection/vision stack present. |
| Network/AI stack | OkHttp/Firebase/Google services properties present | Observed | Exact endpoint/model selection not fully confirmed. |

## Gaps Relevant to JARVIS (code-observed)
- JARVIS has deterministic command routing + `PhoneAutomationManager` but no full OpenRouter structured tool-call executor (tool schemas/tool_call_id/multi-call loop) wired end-to-end.
- JARVIS has background mic/voice services and ownership tests but real-device Moto G96/Android 16 behavior is not verified.
- JARVIS has Vision Camera DI fix but no device-verified preview evidence.
