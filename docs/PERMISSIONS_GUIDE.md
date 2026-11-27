# Permissions & Privacy Guide

JARVIS AI follows strict least-privilege and explicit-consent principles. Every sensitive permission can be inspected and managed in **Permission Dashboard**, with live details in **Service Diagnostics**.

| Permission / Service | Purpose | Enforcement |
| :--- | :--- | :--- |
| `INTERNET` / `ACCESS_NETWORK_STATE` | LLM APIs, ElevenLabs, configurable online TTS, Web Research | Normal permission; cloud voice used only after a network check |
| `RECORD_AUDIO` | Multilingual STT & wake-word monitoring | Runtime prompt; microphone FGS started only after grant |
| `CAMERA` | Flashlight torch, OCR & QR scanning | Runtime prompt |
| `POST_NOTIFICATIONS` | Foreground voice & orb status notifications (Android 13+) | Runtime prompt; Stop / Pause / Resume / Open controls |
| `FOREGROUND_SERVICE_MICROPHONE` | Wake-word foreground service (Android 14+) | Granted with `RECORD_AUDIO`; mic type used only when permitted |
| `FOREGROUND_SERVICE_SPECIAL_USE` | Permission-required status notification and floating orb | Declared with a special-use subtype in the manifest |
| `CALL_PHONE` | Direct dialing after confirmation dialog | Runtime prompt + UI confirmation |
| `SYSTEM_ALERT_WINDOW` | Draggable Holographic Floating Orb | Special Settings Intent; rechecked on every start/resume/restart |
| `WRITE_SETTINGS` | Screen brightness adjustment | Special Settings Intent |
| `BIND_ACCESSIBILITY_SERVICE` | Optional Screenshot (API 28+) & Power Menu | Explicit Android Accessibility consent |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | Optional notification reading | Explicit Android Notification Access |
| `RECEIVE_BOOT_COMPLETED` | Records opt-in recovery intent after a normal restart | Disabled by default; no FGS started from the receiver |

## Foreground Service Behavior
- `VoiceWakeWordService` uses one shared recognizer, waits while the visible Voice Console owns the microphone, and uses an explicit restart action instead of creating duplicate capture loops.
- It uses `FOREGROUND_SERVICE_TYPE_MICROPHONE` only with `RECORD_AUDIO`; without it, a special-use status notification explains that permission is required.
- A timed partial wake lock supports screen-off wake-word listening where Android permits. Battery optimization state is shown in Diagnostics, and the app opens system battery settings for user-controlled changes.
- `FloatingOrbService` uses `TYPE_APPLICATION_OVERLAY` only with `SYSTEM_ALERT_WINDOW`; if permission is revoked, the overlay detaches and state becomes `PERMISSION_REQUIRED`.
- Stop removes the notification. No service promise is made after an explicit **Force Stop**; Android prevents third-party self-restart. Reopen JARVIS to resume.
- Boot recovery is opt-in (`resumeAfterBoot`). The receiver records a pending flag; `MainActivity` restores wake word / orb at the next user-initiated launch, only when their desired states are enabled and permissions remain valid. Android 14+ does not allow a microphone FGS to be launched from `BOOT_COMPLETED`.

## Android API Restrictions Respected
- Wi-Fi toggling opens `Settings.Panel.ACTION_WIFI` (Android 10+ prohibits silent third-party Wi-Fi toggling).
- Bluetooth opens `Settings.ACTION_BLUETOOTH_SETTINGS`.
- Calls and SMS require explicit confirmation in `SensitiveActionDialog`; SMS uses `ACTION_SENDTO` to open the user's messaging app safely.
- PendingIntents are immutable; notification resume actions use foreground-service semantics on API 26+.
