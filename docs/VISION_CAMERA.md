# Camera Vision Companion

## Current flow

1. The user opens **Vision Camera** from the dashboard and taps **Start camera**. Android's camera permission is requested only at that point.
2. CameraX binds preview and analysis to the screen lifecycle. Analysis uses `STRATEGY_KEEP_ONLY_LATEST`, 640×480 target resolution, and a 250 ms minimum interval.
3. ML Kit Face Detection runs on-device with fast mode, landmarks, smile/eye-open probabilities, and face tracking. Face rectangles are transient and are drawn over the live preview. No face image or identity is stored.
4. The Holographic Brain follows actual camera work with `VISION` and `ANALYZING` states. Camera frames are never sent to an AI provider.
5. **Read visible text** runs on-device Latin-script OCR for one requested frame. QR scanning remains in the existing gallery scanner.
6. Voice questions use the existing Android speech recognizer after the user grants microphone permission. `CognitiveBrain` answers from current face observations/OCR or clearly says when a requested capability is unavailable. Bengali/English TTS follows app language settings.
7. Spoken face cues are off by default and can be enabled with an adjustable 10–60 second interval. Smile and closed-eye signals are described as visible cues, never as a claim about a person's feelings.

## Controls and lifecycle

- **Stop camera** unbinds preview and analysis; changing routes also unbinds them through `DisposableEffect` and CameraX lifecycle binding.
- **Switch camera** rebinds the selected front/back lens.
- **Ask by voice** requests microphone permission separately. The status row reports whether the microphone is active.
- The image-analysis executor and ML Kit clients are closed when the screen leaves composition.

## Known limits

- General object/scene detection and image-question answering are not integrated because the repository has no object model. The assistant must state this limitation instead of inventing an object label.
- OCR currently uses ML Kit's Latin recognizer; Bengali-script OCR is not included.
- Eyebrow raising and frowning are not inferred. The available face model supplies landmarks, head angles, smile probability, and eye-open probabilities only.
- Speech recognition behavior depends on the Android recognition service installed on the device and may use that provider's network service. Camera images remain local.
- Physical device performance, overlay alignment across Moto G96 hardware and thermal/battery behavior still require a real-device QA pass.
