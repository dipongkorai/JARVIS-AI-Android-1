# GitHub Reverse-Engineering / Architecture Research

## Required Repositories (cloned/inspected)

| Repo | URL | Commit/Tag evidence | License | Status | Why relevant | Reuse decision |
|---|---|---|---|---|---|---|
| JADX | https://github.com/skylot/jadx | cloned shallow; HEAD `63356dd` (local clone, 2026-12-21) | Apache-2.0 | Active | DEX/APK decompilation, manifest/resources decode, smali/debug workflow; maps to Sonic APK static analysis. | Reference/tooling only; not bundled into JARVIS. No proprietary code copied. |
| Apktool | https://github.com/iBotPeaches/Apktool | GitHub API HEAD `b27469c` (2026-12-14T13:38:53Z) | Apache-2.0 | Active | Decode `AndroidManifest.xml`, resources, smali, rebuild workflows; useful for manifest/resource evidence. | Reference/tooling only; not integrated into app runtime. |
| APKLab | https://github.com/APKLab/APKLab | cloned shallow; HEAD `6ae69b1` (2026-07-16T06:15:19Z) | AGPL-3.0 | Maintained (slower cadence) | VS Code workflow integrating Apktool/jadx/etc. | Reference only. **No code reuse** (AGPL-3.0 copyleft; compliance review required before any reuse). |

## Additional Relevant Repositories (inspected via GitHub API)

| Repo | URL | Commit evidence | License | Status | Why relevant | Reuse decision |
|---|---|---|---|---|---|---|
| openWakeWord | https://github.com/dscripka/openWakeWord | HEAD `368c037` (2025-12-30T16:47:22Z) | Apache-2.0 | Maintained | Open wake-word/phrase detection; relevant to always-on wake-word quality. | Not integrated now (Android runtime/model packaging/latency review needed). Future candidate. |
| android/camera-samples | https://github.com/android/camera-samples | HEAD `154c954` (2026-11-03T16:50:11Z) | No license field reported by API (treat as not reusable without confirmation) | Active | Official CameraX lifecycle/binding patterns. | Reference only; no code copied. |
| MediaPipe | https://github.com/google-ai-edge/mediapipe | HEAD `e9957c0` (2026-12-18T18:22:52Z) | Apache-2.0 | Very active | On-device vision/graph pipelines; Sonic strings show MediaPipe/VisionKit-style screen OCR/detection signals. | Not integrated now (size/ABI complexity). Reference for screen/vision architecture. |
| Termux app | https://github.com/termux/termux-app | HEAD `e61a5be` (2026-12-19T23:24:27Z) | NOASSERTION (API; review needed before reuse) | Very active | Local Linux/LLM execution model relevant to existing Termux-local provider design. | Reference only; no code copied. |
| HomeVoice | https://github.com/Jduroncortiz/HomeVoice | pushed 2026-12-09T13:55:13Z | MIT | Small/active | Offline Vosk wake-word Android assistant + Bluetooth SCO routing patterns. | Reference only; not added as dependency. |
| ARIA | https://github.com/pqrsq/ARIA | pushed 2026-12-12T13:35:58Z | MIT | Small/active | Rule-based parser, permission-aware actions, on-device history patterns. | Reference only; supports deterministic command-router approach. |

## Findings Applied to JARVIS
- Sonic APK evidence shows a **named action/tool dispatch** (`sonic_action`) with local confirmation/follow-up ownership and explicit shutdown/cancel semantics. JARVIS equivalent: keep Android-side validated execution (`IntentParser`/`PhoneAutomationManager`/`DeviceActionPolicy`) and never let model output directly execute privileged actions.
- Sonic shows explicit wake-word variant handling and background voice services. JARVIS already has `VoiceWakeWordService`/`MicOwner`/`VoiceSessionCoordinator`; improvement made in this run was command-routing robustness (natural Bengali/translit parsing, safer app launch, no-silent-unknown fallback) with tests + CI.
- CameraX/MediaPipe references reinforce lifecycle/resource isolation; JARVIS keeps existing camera DI/lifecycle code and does not claim device-verified preview.

## Security/License Compliance
- No proprietary Sonic code/assets copied.
- No AGPL/GPL/no-license code copied into JARVIS.
- No new runtime dependencies added.
