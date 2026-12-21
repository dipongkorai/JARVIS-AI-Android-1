# GitHub Repository Comparison

| Repo | License | Maint. | Fit for JARVIS | Evidence | Decision |
|---|---|---|---|---|---|
| skylot/jadx | Apache-2.0 | High | APK static analysis/decompilation workflow | cloned `63356dd`, README/features | Reference/tool only |
| iBotPeaches/Apktool | Apache-2.0 | High | Manifest/resources/smali inspection | API HEAD `b27469c` | Reference/tool only |
| APKLab/APKLab | AGPL-3.0 | Medium | VS Code RE workflow | cloned `6ae69b1` | Reference only; no code reuse |
| dscripka/openWakeWord | Apache-2.0 | Medium | Wake-word detection | API HEAD `368c037` | Future candidate; not integrated now |
| android/camera-samples | No license field (API) | High | CameraX lifecycle patterns | API HEAD `154c954` | Reference only |
| google-ai-edge/mediapipe | Apache-2.0 | Very high | Screen/vision pipelines | API HEAD `e9957c0` | Reference only (heavy) |
| termux/termux-app | NOASSERTION (review needed) | Very high | Local runtime model | API HEAD `e61a5be` | Reference only |
| Jduroncortiz/HomeVoice | MIT | Small | Vosk wake-word assistant pattern | pushed 2026-12-09 | Reference only |
| pqrsq/ARIA | MIT | Small | Rule-based command parser / permission-aware actions | pushed 2026-12-12 | Reference only |

## Selection Rationale
- Selected repos cover requested areas: reverse engineering (jadx/Apktool/APKLab), wake word (openWakeWord/HomeVoice), camera/vision (camera-samples/MediaPipe), local LLM/runtime (Termux), assistant action routing (ARIA/Sonic evidence).
- No new dependencies added to JARVIS due to build/size/license/compatibility risk; improvements were made in existing native code paths.
