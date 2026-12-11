# Contributing to Yaazh

Thank you for helping improve **Yaazh**! Every contribution—bug report, audio codec improvement, Compose UI polish, test, or documentation update—is welcome.

---

## Development Setup

### Prerequisites
- **Android Studio** (latest stable) or CLI with **JDK 21** and **Gradle Wrapper `9.6.0`**
- **Android SDK:** `compileSdk 37` (minor API 2), `targetSdk 36`, `minSdk 26`
- **Android NDK & CMake:** `ndk;27.3.13750724` and `cmake;3.31.5` (for `:core:audio` native JNI & FFmpeg)

### Building FFmpeg & Running Local Verification

1. Cross-compile LGPL-2.1 FFmpeg binaries (once per NDK/script update):
   ```bash
   chmod +x gradlew scripts/build_ffmpeg_android.sh
   ./scripts/build_ffmpeg_android.sh 7.1.1
   ```
2. Run the full local verification suite before opening a PR:
   ```bash
   ./gradlew test lintDebug :app:lintFdroidDebug :app:lintFullDebug :app:assembleFdroidReleaseLike --no-daemon
   ```

> **Low-RAM Tip:** Append `--max-workers=2` when running Gradle on laptops or smaller CI containers.

---

## Project Conventions

### Architecture & Threading
- Follow the 16-module Clean Architecture + MVVM layout described in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- Keep `:core:model`, `:core:common`, and `:domain` pure Kotlin without Android framework imports.
- Never perform disk I/O, MediaStore queries, metadata tag extraction, bitmap decoding, or network calls on the main thread; debug builds enforce `StrictMode` violations.

### UI & Styling
- Use Material 3 (`androidx.compose.material3`) consistently across all `:feature:*` modules and respect all 4 `ThemeMode` variants (`SYSTEM`, `LIGHT`, `DARK`, `AMOLED_BLACK`).
- Ensure any frequently changing state (such as playback progress) reads cleanly without triggering whole-screen recompositions ([docs/performance.md](docs/performance.md)).

### Privacy, Licensing & Secrets Hygiene
- Maintain **GPL-3.0-or-later** compliance ([LICENSE](LICENSE)) and **LGPL-2.1-or-later** compliance inside FFmpeg ([docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)). Never enable `--enable-gpl` or `--enable-nonfree` in `scripts/build_ffmpeg_android.sh`.
- Preserve Yaazh's **zero-tracking privacy policy** ([PRIVACY.md](PRIVACY.md)): never add telemetry, analytics, or unrequested network calls.
- Never commit keystores, signing passwords, `*-base64.txt` files, `signing.properties`, `keystore.properties`, or unrelated third-party payment handles (upstream's default maintainer UPI handle `sureshsoundararajan18@ptyes` is declared in `gradle.properties`).

### Pull Request Process
1. Fork the repository and branch from `main`.
2. Add or update unit/Robolectric tests alongside behavior changes.
3. Ensure `./gradlew test lintDebug :app:lintFdroidDebug :app:lintFullDebug :app:assembleFdroidReleaseLike --no-daemon` passes cleanly.
4. Keep commits focused with clear descriptions referencing the relevant module or issue, and abide by [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
