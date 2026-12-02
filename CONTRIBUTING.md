# Contributing to Yaazh

Thank you for your interest in contributing to **Yaazh**!

## Development Requirements
- Android Studio (latest stable) or Gradle 9.6+ with JDK 17/21
- Android SDK (API 26+ runtime, Compile SDK 36/37)
- Android NDK & CMake (for building native FFmpeg integration in `:core:audio`)

## Architecture & Code Style
- Follow the multi-module Clean Architecture + MVVM layout described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- Keep `:core:model`, `:core:common`, and `:domain` pure Kotlin without Android framework dependencies.
- Use Material 3 (`androidx.compose.material3`) consistently across all UI modules.
- Preserve Yaazh's **100% offline, zero-tracking, zero-internet-permission** policy.
- Never commit signing keys, keystores, passwords, or secrets.

## Pull Request Checklist
1. Ensure `./gradlew assembleDebug testDebugUnitTest lintDebug` passes locally.
2. Add or update unit/integration tests for new behavior.
3. Document any new codecs or third-party dependencies and verify GPL-3.0-or-later license compatibility.
