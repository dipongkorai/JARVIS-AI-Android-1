# JARVIS AI — Complete Android Voice & Holographic Assistant

<p align="center">
  <img src="branding/banners/jarvis-banner.png" alt="JARVIS AI Banner" width="760" />
</p>

**JARVIS AI** (`com.jarvisai.assistant`) is a modern, production-structured native Android AI assistant built with **Kotlin**, **Jetpack Compose (Material 3)**, **MVVM + Clean Architecture**, **Koin DI**, **Room Database**, **OkHttp SSE Streaming**, **ElevenLabs Neural TTS**, **ML Kit Vision (OCR & QR)**, and **Android Keystore AES-256-GCM** credential encryption.

---

## Core Capabilities

- **7 AI Providers with Independent Encrypted Keys:** OpenAI, Groq, OpenRouter, DeepSeek, Mistral, Together AI, and Cerebras — each with isolated Android Keystore slots, custom model IDs, live `/models` discovery, custom endpoints, and Server-Sent Events (SSE) token streaming.
- **Hybrid Multilingual Voice Engine:** Selectable **Bengali (`bn-BD`, priority)**, **English (`en-US`)**, and **Hindi (`hi-IN`)** speech recognition with real-time RMS audio visualization. Android `TextToSpeech` is primary and offline-capable; configurable cloud TTS is a fallback; ElevenLabs is optional premium synthesis. Status reports the *measured* offline/online voice mode, never a guessed one.
- **Voice Settings & Installation Guidance:** Choose voice engine, installed system voice, speed, pitch, ElevenLabs enable/key/profile, and online endpoint. Bengali voice availability is checked live, with a shortcut to system voice installation when a `bn-BD` voice is missing.
- **ElevenLabs + Native Android TTS Fallback:** Neural voice synthesis via `eleven_multilingual_v2`, custom Voice IDs, voice profile management, account voice syncing, and graceful fallback to Android `TextToSpeech` or cloud TTS when disabled, unkeyed, or offline.
- **Holographic Floating Orb & Wake-Word Service:** Draggable `WindowManager` overlay orb (`SYSTEM_ALERT_WINDOW`) with six animated states and optimized low-power mode, plus a permission-gated foreground microphone wake-word service (`Hey Jarvis`). Explicit Running / Paused / Stopped / Permission Required states, status notifications, and safe restart are shared across the UI and services.
- **Service Diagnostics & Quick Actions:** One dashboard for FGS state, permissions, Bengali voice status, selected engine, battery optimization, wake-word state, wake lock, last error, and restart; a configurable quick-actions screen for common orb taps.
- **Android-Compliant Phone Automation:** Volume, brightness (`WRITE_SETTINGS`), flashlight (`CameraManager`), battery telemetry, generic app launching, Wi-Fi/Bluetooth settings panels, Accessibility-based screenshot & power dialog, YouTube voice search, media controls, and confirmation-gated Calls/SMS.
- **Productivity & Vision Suite:** Room-backed Conversation History, Notes & Reminders, User-Controlled Memory injection, DuckDuckGo/Wikipedia Web Research, and on-device Google ML Kit OCR + QR Scanner.

---

## Project Structure

- `app/` — Full Android application (`presentation`, `domain`, `data`, `network`, `providers`, `voice`, `automation`, `security`, `database`, `services`, `permissions`, `navigation`, `ui`, `utils`)
- `branding/` — Production logos, 512px icon, adaptive icon layers, holographic orb, HUD background, and branding banner
- `docs/` — Detailed technical documentation (`ARCHITECTURE.md`, `API_SETUP.md`, `ELEVENLABS_SETUP.md`, `PERMISSIONS_GUIDE.md`, `BUILD_GUIDE.md`, `PROJECT_OVERVIEW.md`, `MASTER_UPDATE.md`, `TEST_REPORT.md`)
- `.github/workflows/android.yml` — Automated unit tests, lint checks, and debug APK builds with Android SDK 35 provisioning

---

## Quick Start

1. Open the root directory in **Android Studio** (Ladybug or newer) with **JDK 17** and **Android SDK Platform 35**.
2. Build & run unit tests:
   ```sh
   ./gradlew testDebugUnitTest
   ./gradlew assembleDebug
   ```
3. Launch the app, complete onboarding, add your provider API key(s) in **API Key Management**, and start chatting or speaking.

See [docs/BUILD_GUIDE.md](docs/BUILD_GUIDE.md), [docs/MASTER_UPDATE.md](docs/MASTER_UPDATE.md), and [docs/API_SETUP.md](docs/API_SETUP.md) for full details. Build/test verification status is recorded honestly in [docs/TEST_REPORT.md](docs/TEST_REPORT.md).

> **Force Stop note:** Android blocks app-initiated recovery after an explicit Force Stop. Opt-in boot recovery records a pending flag and restores services at the next app launch, only when permissions are still granted; Android 14+ does not allow microphone foreground service startup directly from `BOOT_COMPLETED`.
