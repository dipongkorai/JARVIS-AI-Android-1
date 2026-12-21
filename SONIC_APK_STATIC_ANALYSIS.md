# SONIC APK Static Analysis (Evidence-Based)

## Scope / Limits
- APK (user-provided, analyzed in place): `/data/user/0/ai.antigem/files/home/.antigem/uploads/77e14ea26ca14324/SONIC-2.0-release.apk` (59,349,126 bytes)
- Method: static inspection only (`unzip -l`, `python zipfile`, `strings` on APK/dex, manifest binary presence). No jadx/apktool binaries installed in environment; no dynamic instrumentation, no DRM/auth bypass, no proprietary source extraction/reuse.
- Evidence is limited to observable metadata/strings/resources. Decompiled Java/Smali not produced.

## Package / Identity Evidence (from dex strings)
- Package: `com.project.sonic`
- Classes observed: `Lcom/project/sonic/MainActivity;`, `Lcom/project/sonic/SonicApplication;`, `Lcom/project/sonic/SonicService;`, `Lcom/project/sonic/SonicNotificationService;`, `Lcom/project/sonic/background/SonicTileService;`, `Lcom/project/sonic/background/SonicVoiceService;`, `Lcom/project/sonic/ui/camera/CaptureActivity;`, `Lcom/project/sonic/voiceinteraction/SonicRecognitionService;`, `Lcom/project/sonic/voiceinteraction/SonicVoiceInteractionService;`, `Lcom/project/sonic/voiceinteraction/SonicVoiceSessionService;`
- Hilt markers: `_com_project_sonic_SonicApplication` (aggregated root / processed root sentinel)
- Brand strings: `SONIC`, `Theme.SONIC`, `sonic_ink/sonic_mountains/sonic_water`

## Components / Architecture Signals
- Foreground/background voice: `SonicVoiceService`, `SonicService`, `SonicNotificationService`, `SonicTileService`.
- Voice interaction/recognition: `SonicRecognitionService`, `SonicVoiceInteractionService`, `SonicVoiceSessionService`.
- Camera capture: `CaptureActivity`.
- Wake-word/assistant trigger patterns (strings): `hey sonic`, `wake up sonic`, `sonic wake up`, regexes for `sonic/sonik/sonnic/sonick/sonix/zonic` with prefixes.
- Live conversation / Gemini Live references: `GeminiLiveSession`, `LiveConversationControl`, `LiveConnectivityHandoff`, `requestQueuedReply`, `dispatchLocalInput`.
- Tool/action routing pattern: strings like "For phone actions ALWAYS call sonic_action..." and actions `youtube.subscribe`, `meta.shutdown`, `meta.cancel`; indicates structured action/tool dispatch with local follow-up/confirmation ownership.
- Screen/vision ML signals: `ScreenOcrCalculator`, `ScreenSelectorCalculator`, `screen_detection_*`, `play-services-mlkit-text-recognition*`, MediaPipe/VisionKit graph-service strings. Indicates on-device screen/text detection/vision stack.

## Resource/Package Observations
- APK entries: 4541. Contains `classes.dex`, `resources.arsc`, `lib/` (20 entries), `assets/` (24), large `com/` tree (4153 entries), Kotlin/OkHttp/Firebase/ML Kit properties.
- Native libs present (`lib/`) — not enumerated beyond presence.

## Security/Legal Notes
- No proprietary Sonic code, keys, or protected assets copied into JARVIS.
- No DRM/licensing/authentication bypass performed.
- Observations are for compatibility/architecture learning; JARVIS implementation must be independent.
