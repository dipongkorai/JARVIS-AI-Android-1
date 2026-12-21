# Command Routing Reliability Update

- Base branch: `s15-sonic-intelligence-upgrade`
- Base HEAD: `650bbe50450e017c53782f9df8e29c3f41790e42`
- Scope: deterministic local command parsing, app launching, screen tap-target normalization, and background unknown-command handling.
- This update does not delete or replace existing features.

## Changes

1. `AssistantIntent.kt`
   - Added common Bengali and romanized Bengali synonyms for flashlight, volume, and brightness.
   - Expanded app-open phrases for Facebook, WhatsApp, Chrome, Camera, Settings, and YouTube.
   - Fixed the `open maps to/for <destination>` parsing precedence so these phrases become navigation requests rather than being swallowed as a generic Maps launch.
   - Removes Bengali button words from screen tap commands, so phrases such as `সার্চ বাটনে ক্লিক করো` resolve to the visible target `সার্চ`.

2. `PhoneAutomationManager.kt`
   - Known apps use deterministic package IDs first (Facebook, WhatsApp, Instagram, YouTube, Chrome, Gmail, Maps, Messenger, Telegram).
   - Settings uses Android's Settings action; Camera uses the system image-capture action.
   - Generic installed-app lookup now prefers an exact launcher label; ambiguous partial matches are rejected rather than launching an arbitrary app.
   - Launch failures are converted into a truthful `AutomationOutcome` instead of escaping as an exception.

3. `BackgroundCommandDispatcher.kt`
   - Treats `listOf(AssistantIntent.None)` as an unknown command before execution.
   - Gives a direct user-facing explanation rather than sending an unsupported sentinel to the Android action executor.

4. `IntentParserTest.kt`
   - Added tests for Bengali/romanized commands, common app phrases, Maps destination handling, and Bengali screen-button suffixes.

## Verification status

- The uploaded archive's key source files were matched against GitHub blob SHAs on the specified branch before editing.
- The repository Gradle test command could not start: the Gradle wrapper distribution was not cached and this environment could not resolve `services.gradle.org`.
- This environment has no configured Android SDK (`ANDROID_HOME` is unset), so Android lint, APK build, and device tests were not run here.
- No test pass or physical-device success is claimed.
- The repository CI workflow currently triggers on `main`/`master` pushes and pull requests, not direct pushes to this feature branch.

## Still open

- Production OpenRouter structured tool calling (tool schemas, capability handling, tool-call correlation, bounded execution loop) is not implemented by this patch.
- Camera preview, background microphone, Accessibility service and screen-sharing end-to-end behavior still require physical Moto G96 / Android 16 validation.
- This patch improves deterministic command coverage; it does not claim universal natural-language Android control.
