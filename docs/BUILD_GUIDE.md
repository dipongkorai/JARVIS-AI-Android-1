# Build & Deployment Guide

## Prerequisites
- **JDK:** 17 (Temurin / OpenJDK 17)
- **Android SDK:** Platform 35 (Android 15), Build Tools 35.0.0
- **Gradle:** 8.9 (included via wrapper `./gradlew`; if not executable, run `bash gradlew ...` or `chmod +x gradlew`)
- **AGP:** 8.7.3 | **Kotlin:** 2.0.21 | **KSP:** 2.0.21-1.0.27

Set `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) to the SDK directory, or create `local.properties` with `sdk.dir=/absolute/path/to/Android/Sdk`. Gradle cannot configure Android tasks without a valid SDK.

## Local Build Commands
```sh
# JVM unit tests (includes pure voice/service/orb routing tests)
./gradlew testDebugUnitTest

# Static analysis
./gradlew lintDebug

# Build unsigned debug APK
./gradlew assembleDebug

# Instrumentation test (requires device/emulator)
./gradlew connectedAndroidTest

# Build minified release APK (requires signing config)
./gradlew assembleRelease
```

Output debug APK path:
`app/build/outputs/apk/debug/app-debug.apk`

## CI/CD (GitHub Actions)
Push this project to GitHub. The workflow at `.github/workflows/android.yml` provisions JDK 17 and Android SDK 35 (platform-tools, platform 35, build-tools 35.0.0), then runs `testDebugUnitTest`, `lintDebug`, and `assembleDebug`, uploading the APK and test reports as artifacts.

## Verification Status of This Package
Pure Kotlin routing tests were compiled with `kotlinc` and passed locally (17 tests). A full Android Gradle build was **not** performed in the packaging environment because no Android SDK was installed. See `docs/TEST_REPORT.md` for the exact limitation.
