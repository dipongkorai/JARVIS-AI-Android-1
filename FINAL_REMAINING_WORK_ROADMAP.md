# FINAL_REMAINING_WORK_ROADMAP

Priorities (from TOTAL_PROJECT_AUDIT.md and FINAL_MASTER_UPGRADE_REPORT.md).

P0 — Critical blockers (device-dependent, cannot be done in this environment):
1. Physical Moto G96 5G / Android 16 validation: wake word, background service survival, mic FGS behavior, MediaProjection revocation, accessibility, screen capture.
2. Confirm on device whether the WAKE_WORD session truly survives backgrounding and whether any OEM battery policy kills the FGS.

P1 — Important functionality:
1. Cross-app autonomous re-planning (currently stop-and-require-replan).
2. Persistent lifecycle diagnostics (survive process death).
3. Keystore-backed API key storage (SecretStore migration).
4. FGS kill/interruption observability.

P2 — Quality and reliability:
1. Compose UI tests / emulator infrastructure.
2. Consolidate parallel state buses (ServiceStatusBus, OrbStateBus, ScreenCaptureBus, ScreenAgentBus, VoiceSessionCoordinator) into one hub, only where tests allow.
3. Dead-code review for unused engines (SpeechDeliveryPlanner, SpeechOutputFormatter, AlarmScheduler, BatteryOptimizationHelper, ContactResolver, WeatherProvider, DeviceLocationProvider usage).

P3 — Polish:
1. Professional UI/UX pass (typography, spacing, transitions) — device rendering validation required.

## Features still PARTIAL
- S16 Screen Agent (S16.1–S16.7 implemented; cross-app re-planning and universal compatibility not).
- Background runtime (code-verified; device validation missing).
- Local AI (no bundled GGUF model; honest "unavailable" reporting, no fake offline claims).
- Camera (policy + engines unit tested; device camera not validated).
