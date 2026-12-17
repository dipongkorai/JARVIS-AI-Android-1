<div align="center">

# JARVIS AI

**A native Android voice & holographic assistant with seven AI providers.**

![Developer](https://img.shields.io/badge/Developer-DIPONGKOR-2F6BFF?style=for-the-badge)
![Role](https://img.shields.io/badge/App%20Developer%20%7C%20Web%20Developer%20%7C%20AI%20Enthusiast-3DE0FF?style=flat-square&color=3DE0FF)
![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)

<img src="branding/banners/jarvis-banner.png" alt="JARVIS AI banner" width="760" />

</div>

---

## Overview

JARVIS AI (`com.jarvisai.assistant`) is a production-structured native Android assistant built with Kotlin, Jetpack Compose (Material 3), MVVM + Clean Architecture, Koin DI, Room, OkHttp SSE streaming, ElevenLabs neural TTS, ML Kit vision and Android Keystore AES-256-GCM credential encryption.

## Features

- **7 AI providers** — OpenAI, Groq, OpenRouter, DeepSeek, Mistral, Together AI and Cerebras, each with an isolated encrypted key slot, custom model IDs, `/models` discovery, custom endpoints and SSE token streaming.
- **Hybrid multilingual voice** — Bengali (`bn-BD`, priority), English (`en-US`) and Hindi (`hi-IN`) speech recognition, live RMS visualizer, native offline-capable `TextToSpeech`, optional cloud TTS and ElevenLabs premium synthesis.
- **Voice settings** — engine, system voice, speed, pitch, ElevenLabs key/profile, plus live Bengali voice availability check and a shortcut to install a `bn-BD` voice.
- **Holographic floating orb & background voice** — draggable `WindowManager` overlay with six animated states, and an opt-in foreground microphone service ("Hey Jarvis") that listens for the wake phrase, accepts follow-up commands for 45 seconds, runs short command chains in order, shows per-step progress and exposes a Cancel task action. Android permissions, battery policy and Force Stop still apply.
- **Diagnostics & quick actions** — FGS state, permissions, voice status, battery optimization, wake-word state, wake lock, last error and restart in one dashboard.
- **Live task activity** — home dashboard card reflects listening, thinking, speaking and background voice status, with an active progress indicator while a request is running.
- **Holographic brain dashboard** — Uses the supplied brain animation with real listening, thinking, processing, responding, offline and error states. State-linked neural pulses, validated-network indicator, and low-power frame throttling; see [`docs/BRAIN_ANIMATION.md`](docs/BRAIN_ANIMATION.md).
- **Phone automation** — volume, brightness, flashlight, battery telemetry, app launching, Wi-Fi/Bluetooth panels, screenshot/power dialog, YouTube voice search, media controls, confirmation-gated Calls/SMS, and WhatsApp message drafts prepared through explicit Accessibility consent.
- **Productivity & vision** — Room conversation history, notes & reminders, user-controlled memory injection, DuckDuckGo/Wikipedia research, on-device ML Kit OCR + QR scanner, and an opt-in CameraX face-tracking companion with spoken Bengali/English camera questions. See [`docs/VISION_CAMERA.md`](docs/VISION_CAMERA.md).
- **Cognitive routing** — A pure Kotlin brain policy routes allowlisted device commands locally, online Research requests to web lookup, online conversation to the selected specialist/provider, and cloud-required requests to a localized offline response when internet is unavailable. This is a bounded router, not an autonomous planner.

## Technology stack

| Layer | Technology |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 |
| Architecture | MVVM, Clean Architecture, Koin DI |
| Network | OkHttp SSE streaming |
| Storage | Room, EncryptedSharedPreferences / Android Keystore |
| AI / Voice | 7 LLM providers, ElevenLabs, Android TTS |
| Build / CI | Gradle Kotlin DSL, GitHub Actions (SDK 35) |

## Project structure

```
app/          presentation, domain, data, network, providers, voice,
              automation, security, database, services, permissions,
              navigation, ui, utils
branding/     logos, 512px icon, adaptive icons, orb, HUD background, banner
docs/         ARCHITECTURE, API_SETUP, ELEVENLABS_SETUP, PERMISSIONS_GUIDE,
              BUILD_GUIDE, PROJECT_OVERVIEW, APP_WORKFLOW, BRAIN_ANIMATION,
              DEVELOPMENT_ROADMAP,
              MASTER_UPDATE, TEST_REPORT, VISION_CAMERA
```

## Installation

1. Android Studio (Ladybug or newer), JDK 17 and Android SDK Platform 35.
2. Clone/open the repository root.
3. Build: `./gradlew testDebugUnitTest && ./gradlew assembleDebug`.
4. Install `app/build/outputs/apk/debug/app-debug.apk`.

## Configuration

Add provider keys in the in-app **API Key Management** screen; each provider is stored in its own Keystore slot. See [`docs/API_SETUP.md`](docs/API_SETUP.md) and [`docs/ELEVENLABS_SETUP.md`](docs/ELEVENLABS_SETUP.md). No key values are committed to this repository.

## Usage

Launch the app, complete onboarding, add at least one provider key, then chat or speak. Enable the overlay orb and wake-word service only after reviewing the permission prompts. The diagnostics dashboard reports actual service/voice state.

For a WhatsApp draft, say `Hey Jarvis, send WhatsApp message to Alex saying I will be there at six` (or use `: MESSAGE` as a delimiter). JARVIS shows the contact and message for review, then opens WhatsApp or WhatsApp Business and prepares the draft after confirmation. Check the contact and text in WhatsApp and tap **Send** yourself; JARVIS does not send the message automatically. This requires the optional Accessibility Service.

For short device command chains, say `Hey Jarvis, turn on flashlight then open YouTube`. JARVIS runs up to five recognized allowlisted steps in order and updates the voice notification as it goes. Use **Cancel task** in that notification to stop the current chain; sensitive actions are confirmed separately.

## Security notes

- Keys are encrypted with AES-256-GCM in Android Keystore and kept per provider.
- Overlay (`SYSTEM_ALERT_WINDOW`), microphone and call/SMS access are opt-in; Calls/SMS require explicit confirmation.
- Force-stopped apps cannot self-restart on Android; boot recovery is an opt-in flag and Android 14+ blocks microphone FGS startup from `BOOT_COMPLETED`.

## Build and deployment

GitHub Actions (`.github/workflows/android.yml`) provisions SDK 35, runs unit tests/lint and uploads a debug APK. See [`docs/BUILD_GUIDE.md`](docs/BUILD_GUIDE.md) and [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md).

## Roadmap

Planned work is tracked in [`docs/MASTER_UPDATE.md`](docs/MASTER_UPDATE.md); no unimplemented capability is presented as released here.
The audited status and phased acceptance criteria for the Cognitive Brain, memory, agents, offline support, provider routing and privacy are in [`docs/DEVELOPMENT_ROADMAP.md`](docs/DEVELOPMENT_ROADMAP.md).

## Contributing

Issues and pull requests are welcome via the repository's Issues tab. Keep source changes small and verified; do not commit credentials.

## License

MIT — see [LICENSE](LICENSE).

## Developer

**DIPONGKOR** · App Developer | Web Developer | AI Enthusiast
[GitHub](https://github.com/dipongkorray553-crypto)
