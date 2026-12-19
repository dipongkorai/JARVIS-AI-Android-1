# JARVIS AI — Project Overview

See [APP_WORKFLOW.md](APP_WORKFLOW.md) for the end-to-end workflow across chat, specialist modes, voice, background commands, confirmations, and local memory.
See [DEVELOPMENT_ROADMAP.md](DEVELOPMENT_ROADMAP.md) for the source audit, current capability boundaries, and phased implementation criteria.
See [BRAIN_ANIMATION.md](BRAIN_ANIMATION.md) for the Dashboard brain states, asset handling, and rendering/performance notes.
See [S11_IMPLEMENTATION_REPORT.md](S11_IMPLEMENTATION_REPORT.md) for the local Action Timeline, privacy ledger contract and verification evidence.
See [S12_IMPLEMENTATION_REPORT.md](S12_IMPLEMENTATION_REPORT.md) for the Real Provider Intelligence, Streaming Control & Response Recovery, Unified Brain & Conversation Memory, Bengali Intelligence/Voice/Security and integration verification.

## Identity & Aesthetic
- **App Name:** JARVIS AI
- **Package Name:** `com.jarvisai.assistant`
- **Visual Identity:** Deep obsidian black (`#03050C`), holographic neon cyan (`#57D7FF`), electric purple (`#8B5CF6`), and electric-blue arc-reactor lighting.

## Implemented Screens (26 Total)
1. **Splash Screen** — Branded entry screen with Android 12+ SplashScreen API integration.
2. **Onboarding** — 3-step introduction covering encryption, multilingual voice, and explicit consent.
3. **Home Dashboard** — State-driven holographic brain animation, live activity status, responsive quick navigation grid, chronological recent-activity feed (notes, conversations and timeline events) with `VIEW ALL`, and Service Diagnostics tile.
4. **Module Launcher** — 20-tile launcher opening every secondary feature; includes Skills Center and Activity Timeline alongside tools, voice, vision and settings.
5. **AI Chat Screen** — Real-time SSE token streaming, conversation context, voice input, confirmation modals, and selectable Research / Developer / Personal / Document specialist modes. Research mode adds live DuckDuckGo / Wikipedia context when available; Document mode analyzes supplied text.
6. **Voice Assistant Screen** — Fullscreen HUD voice console with live RMS pulsing and transcript display.
7. **Holographic Orb Interface** — Controls for `FloatingOrbService`, wake word, gestures, low-power mode, and overlay permission.
8. **Skills Center** — Installed Skills, import/create flows and read-only Skill execution audit rows.
9. **Activity Timeline** — Local action, confirmation and merged read-only Skill-audit timeline with category filters, live counts, privacy-safe JSON export and confirmed clear of only the local ledger.
10. **AI Provider Settings** — Switch among OpenAI, Groq, OpenRouter, DeepSeek, Mistral, Together AI, and Cerebras; fetch live `/models`.
11. **API Key Management** — Isolated AES-256-GCM encrypted slots per provider and ElevenLabs.
12. **ElevenLabs Voice Settings** — Toggle neural synthesis, configure API key/profile, and sync account voices.
13. **Voice Profile Manager** — Select presets, register custom Voice IDs, and preview audio.
14. **Language & Voice Settings** — Choose `bn-BD` / `en-US` / `hi-IN`, voice engine, installed system voice, speed, pitch, and online endpoint.
15. **Personalization** — Preferred name and tone preferences used in prompts.
16. **Phone Automation Dashboard** — Sliders and quick triggers for volume, brightness, torch, battery, panels, YouTube, Reels, and confirmed Calls/SMS/WhatsApp actions.
17. **Permission Dashboard** — Live consent inspector for runtime and special Android permissions.
18. **Service Diagnostics** — FGS, mic/overlay/notification permissions, Bengali TTS availability, voice engine, battery optimization, wake word, wake lock, last error/timestamp, and restart controls.
19. **Quick Actions** — User-configurable orb tap actions (double-tap and long-press are opt-in).
20. **Notes & Reminders** — Persistent Room-backed productivity manager.
21. **Conversation History** — Manage and resume saved multi-turn chat sessions.
22. **User Memory Settings** — Manage custom system prompts and toggleable user facts.
23. **OCR & QR Tools** — On-device Google ML Kit text extraction and QR/barcode scanning.
24. **Vision Camera** — On-device ML Kit face/object cues and OCR with transient frames (never stored or uploaded).
25. **Web Research** — Live DuckDuckGo Instant Answer and Wikipedia lookup.
26. **About JARVIS** — Architecture summary and external data transmission disclosure.

## Voice Chain at a Glance
- Speech input: Android SpeechRecognizer with `bn-BD` first, then `en-US` and `hi-IN`.
- Speech output: measured Android TTS (offline when a real on-device voice exists) → configured online TTS (endpoint template expanded and validated through `EndpointSecurity`) → optional ElevenLabs premium (only when explicitly enabled and keyed) → English fallback → honest `NONE`.
- Spoken language follows the reply's detected script (Bengali/Hindi) over the saved preference; offline speech input is never guaranteed by Android, and the diagnostics rows state measured capability only.

## Background Services at a Glance
- `VoiceWakeWordService`: one microphone capture loop, microphone FGS only with permission, timed wake lock, pause/resume/restart, and status notification.
- `FloatingOrbService`: `TYPE_APPLICATION_OVERLAY` drag overlay, live gesture settings, low-power mode, and restart.
- `ServiceStatusBus`: shared Running / Paused / Stopped / Permission Required state; `JarvisServiceController`: single start/stop/restart entry point.

## Responsive UI
- Dashboard tiles use a width-aware one, two, or three column grid. Chat agent controls scroll horizontally on narrow screens, and glass cards animate size changes.
- Dashboard brain animation scales to the screen, follows mic / request / TTS / error / connectivity state, and slows or freezes in low-power/offline mode.
