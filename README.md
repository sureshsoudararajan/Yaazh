<div align="center">

# Yaazh

**Open-source, offline-first Android music player built with Material 3, Jetpack Compose, Media3 ExoPlayer, and LGPL FFmpeg**

[![Android CI](https://github.com/sureshsoudararajan/Yaazh/actions/workflows/ci.yml/badge.svg)](https://github.com/sureshsoudararajan/Yaazh/actions/workflows/ci.yml)
[![Yaazh Release](https://github.com/sureshsoudararajan/Yaazh/actions/workflows/release.yml/badge.svg)](https://github.com/sureshsoudararajan/Yaazh/actions/workflows/release.yml)
![Platform](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
![API](https://img.shields.io/badge/API-26%2B%20(Android%208.0%2B)-brightgreen)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.10-7F52FF?logo=kotlin&logoColor=white)
[![License: GPL v3+](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](LICENSE)

</div>

---

Yaazh is a 16-module Jetpack Compose music player designed for local audio libraries on Android 8.0+ (`minSdk 26`, `targetSdk 36`, `compileSdk 37.2`). Local music playback and library management are 100% offline on-device with zero ads and zero telemetry, while the `INTERNET` permission is used strictly for optional LRCLIB (`lrclib.net`) lyrics fetching.

## Privacy & Permission Guarantees

- **Zero Telemetry & Zero Ads:** No analytics SDKs, crash reporters, user accounts, or tracking identifiers anywhere in the dependency graph ([PRIVACY.md](PRIVACY.md)).
- **Offline Audio Engine:** Native FFmpeg binaries (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) are compiled under **LGPL-2.1-or-later** with `--disable-network`, `--disable-encoders`, and `--disable-muxers` ([docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)).
- **Opt-In Online Lyrics Only (`INTERNET`):** Used strictly when **Fetch Lyrics Online (LRCLIB)** is enabled in Settings or when you tap **Get Lyrics** / **Fetch Lyrics** / search lyrics manually. Sends cleaned `track_name`, optional `artist_name`/`album_name`, and `duration` directly to `lrclib.net`.
- **Nearby Devices (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`):** Requested with `android:usesPermissionFlags="neverForLocation"` on Android 12+ strictly to detect and route playback with paired Bluetooth headphones and speakers.
- **Scoped Local Storage & Notifications:** Requests `READ_MEDIA_AUDIO` (or `READ_EXTERNAL_STORAGE` on API ≤ 32) for library discovery, SAF folder grants for file/tag modifications (with optional `MANAGE_EXTERNAL_STORAGE` in the GitHub `full` flavor only; omitted from the `fdroid` flavor), and `POST_NOTIFICATIONS` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` for lock-screen and notification media controls.

---

## Screenshots

| Home | Library | Playlists | Settings |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/Home.png" alt="Yaazh Home Screen" width="210" /> | <img src="docs/screenshots/Library.png" alt="Yaazh Library Screen" width="210" /> | <img src="docs/screenshots/Playlists.png" alt="Yaazh Playlists Screen" width="210" /> | <img src="docs/screenshots/Settings.png" alt="Yaazh Settings Screen" width="210" /> |

---

## Architecture Overview

Yaazh follows Clean Architecture + MVVM across 16 Gradle modules with unidirectional Compose state flow and strict separation between pure Kotlin domain/models (`:core:model`, `:core:common`, `:domain`) and Android frameworks.

```mermaid
flowchart TB
    APP[":app<br/>Navigation, MainActivity, RemoteViews Widgets, Baseline Profile"] --> FEAT["Feature Modules<br/>:feature:home · :feature:library · :feature:player<br/>:feature:search · :feature:playlist · :feature:equalizer · :feature:settings"]
    APP --> CORE_UI[":core:ui<br/>Material 3 Theme, 12 Presets, Vinyl/Wave Components"]
    APP --> CORE_AUDIO
    FEAT --> DOMAIN[":domain<br/>Pure Kotlin Repository Contracts & Use Cases"]
    FEAT --> CORE_UI
    DATA[":data<br/>MediaStore/SAF Scanner, Tag Editor, M3U, LRCLIB Client"] --> DOMAIN
    DATA --> CORE_DB[":core:database<br/>Room 2.8 + FTS4 Search & Lyrics Cache"]
    DATA --> CORE_DS[":core:datastore<br/>Jetpack DataStore Preferences"]
    DATA --> CORE_AUDIO[":core:audio<br/>YaazhMediaSessionService, Media3 1.11, DSP, FFmpeg 7.1.1 JNI"]
    CORE_DB --> CORE_MODEL[":core:model<br/>Immutable Models & Theme Enums"]
    CORE_DS --> CORE_MODEL
    CORE_AUDIO --> CORE_COMMON[":core:common<br/>Dispatchers, Formatters, PathValidator"]
    DOMAIN --> CORE_MODEL
```

### Dual-Tier Audio & Lyrics Pipeline

```mermaid
flowchart LR
    TRACK["Local Audio File<br/>(MediaStore / SAF / File)"] --> DETECTOR{"Format & Codec<br/>Router"}
    DETECTOR -->|"Tier 1: MP3, AAC, WAV,<br/>FLAC, Vorbis, Opus, AMR"| MEDIA3["Media3 ExoPlayer 1.11.1<br/>Hardware / Platform MediaCodec"]
    DETECTOR -->|"Tier 2 Fallback: ALAC, WMA, APE,<br/>WavPack, TTA, AC-3, E-AC-3, DTS, DSD, MKA, CAF"| FFMPEG["LGPL FFmpeg 7.1.1 Native JNI<br/>(-O3 + ARM NEON)"]
    MEDIA3 --> DSP["Yaazh Audio Processor<br/>ReplayGain, Balance, Mono, Fade"]
    FFMPEG --> DSP
    DSP --> OUT["AudioTrack + 5/10-Band Equalizer + MediaSession"]

    LYRICS_REQ["Open Now Playing / Get Lyrics"] --> CACHE["1. Room Lyrics Cache"]
    CACHE -->|Miss| EMB["2. Embedded Tags + Sidecar .lrc/.txt<br/>(Promo Watermark Filter)"]
    EMB -->|"Miss & Opt-in"| LRC1["3. LRCLIB Title + Artist"]
    LRC1 -->|Miss| LRC2["4. LRCLIB Cleaned Title Alone"]
    LRC2 -->|Miss| LRC3["5. LRCLIB First Two Words Fallback"]
```

---

## Core Features

### Dual-Tier Audio Playback & DSP Engine
- **Broad Format Support:** Native Media3 (`MP3`, `AAC`, `WAV`, `FLAC`, `OGG Vorbis`, `Opus`, `AMR`) paired with a custom C++ JNI / LGPL-2.1 FFmpeg 7.1.1 pipeline supporting `ALAC`, `WMA` (`v1`/`v2`/`pro`/`lossless`), `AIFF`, `APE`, `WavPack`, `TTA`, `AC-3`, `E-AC-3`, `DTS`, `DSD` (`DSF`/`DFF`), `MKA`, and `CAF`.
- **Media3 Session Service:** Persistent foreground `YaazhMediaSessionService` with lock-screen artwork/metadata, windowed active ExoPlayer playback queue (`±50` tracks with paginated `MediaLibrarySession` browsing), Bluetooth AVRCP controls, gapless playback, crossfade, pause/resume fade, speed (`0.5x–3.0x`) and pitch controls, skip silence, sleep timer, shake-to-skip, startup session resume, and per-track decoder diagnostics.
- **Audio DSP & Equalizer:** Built-in `YaazhAudioProcessor` handling ReplayGain, soft-limited gain/volume boost, stereo balance, mono downmix, and a lazily attached 5/10-band equalizer with persisted effect states, **14 built-in presets**, and custom user presets.

### Synced Lyrics & Cascading LRCLIB Lookup
- **Priority Pipeline:** Checks local Room lyrics cache, then embedded tags (`ID3v2` `SYLT`/`USLT`, `FLAC` Vorbis comments, `MP4` `©lyr`), then same-folder `.lrc`/`.txt` sidecars, automatically filtering promotional site watermark lines before display.
- **Cascading Online Search (`lrclib.net`):** Automatically strips tags/URLs (`- MassTamilan.com`, `[320kbps]`, etc.) via `LyricsNormalizer` and cascades through `Title + Artist` → `Title alone` → `First two words` without extra user prompts when local lyrics are missing.
- **Interactive Controls:** Always-available **Get Lyrics**, **Add .LRC**, and **Paste Lyric** actions, user-drag-aware auto-scroll (`collectIsDraggedAsState`), tap-to-seek lines, fullscreen lyrics mode, adjustable text size, and a Home-screen **Fetch Lyrics** shortcut for batch library updates.

### Library, Search & Metadata Editor
- **Incremental Local Scanner:** Coroutine-backed MediaStore + Storage Access Framework (SAF) indexer with folder exclusion filters, `autoScanOnStartup` toggle, empty-scan wipe guard, 13 smart/browsing categories (`All Songs`, `Albums`, `Artists`, `Albums by Artist`, `Genres`, `Folders`, `Playlists`, `Recently Added`, `Recently Played`, `Most Played`, `Favorites`, `Downloads`, `Large Files`), and M3U/M3U8 playlist import/export.
- **Lyrics Availability & Stats:** Shows a **Lyrics available** badge and filter chip on tracks with local/cached lyrics, and tracks actual playback listening duration alongside isolated `song_stats` play counts.
- **Room FTS4 Instant Search:** Fast full-text search across tracks, artists, albums, and genres paired with audio format filter chips and synchronous `TextFieldValue` input handling to prevent fast-typing letter reordering.
- **Background Tag & Art Editor:** View metadata and edit `ID3v2` (MP3) / `Vorbis Comments` (FLAC) tags and embedded album art cleanly off the main thread (`Dispatchers.IO`) while preserving existing unedited frames and rolling back failed writes.

### Material 3 Customization & Home Screen Widgets
- **Deep Personalization:** **12 theme color presets** (plus custom accent colors & Material You dynamic colors), Light / Dark / System / AMOLED Black modes (with high-contrast AMOLED Now Playing typography & controls), **12 Now Playing artwork styles** (Vinyl Disc, Holographic CD, Cassette Reels, Pulsing Halo, Vinyl + Sleeve, Orbit Rings, Material Card, Polaroid Frame, Hexagon Badge, Aurora Glow, Breathing Cover, Spinning Tile), **6 progress bar styles**, customizable Home sections, and list density controls.
- **Native RemoteViews Home Widgets:** Direct `AppWidgetProvider` **Compact (`YaazhCompactWidgetReceiver`)** and **Large (`YaazhLargeWidgetReceiver`)** widgets with crisp native vector icons, density-scaled corner radii (`0–32 dp`), artwork thumbnails, audio format pill, Play/Pause/Previous/Next controls, **4 widget themes**, and **1%–100% background transparency** slider.

---

## Downloading & Verifying Official Releases

Signed multi-architecture APKs, debug APKs, R8 `mapping.txt`, and `SHA256SUMS.txt` are published automatically on [GitHub Releases](https://github.com/sureshsoudararajan/Yaazh/releases) whenever a release tag (`v*`) is pushed.

### Release Asset Matrix (`v1.0.3`)

Every release publishes both the **F-Droid (`fdroid`)** variant (omits `MANAGE_EXTERNAL_STORAGE`, uses MediaStore + SAF only) and the **Full (`full`)** GitHub variant (optional All Files Access):

| Asset File | Target Devices / Purpose | Variant |
| :--- | :--- | :--- |
| `yaazh-v1.0.3-fdroid-arm64-v8a.apk` | Modern 64-bit ARM phones & tablets (**Recommended F-Droid ABI**) | Signed Release (R8, `fdroid`) |
| `yaazh-v1.0.3-fdroid-armeabi-v7a.apk` | Older 32-bit ARM devices | Signed Release (R8, `fdroid`) |
| `yaazh-v1.0.3-fdroid-x86_64.apk` | Android x86_64 emulators / Chromebooks | Signed Release (R8, `fdroid`) |
| `yaazh-v1.0.3-fdroid-x86.apk` | Legacy 32-bit x86 emulators | Signed Release (R8, `fdroid`) |
| `yaazh-v1.0.3-fdroid-universal.apk` | Fat APK containing all 4 ABIs | Signed Release (R8, `fdroid`) |
| `yaazh-v1.0.3-full-arm64-v8a.apk` | 64-bit ARM with optional All Files Access | Signed Release (R8, `full`) |
| `yaazh-v1.0.3-full-armeabi-v7a.apk` | 32-bit ARM with optional All Files Access | Signed Release (R8, `full`) |
| `yaazh-v1.0.3-full-x86_64.apk` | x86_64 with optional All Files Access | Signed Release (R8, `full`) |
| `yaazh-v1.0.3-full-x86.apk` | x86 with optional All Files Access | Signed Release (R8, `full`) |
| `yaazh-v1.0.3-full-universal.apk` | Fat `full` APK containing all 4 ABIs | Signed Release (R8, `full`) |
| `yaazh-v1.0.3-debug.apk` | Single universal `full` debug APK containing all 4 ABIs (`StrictMode` enabled) | Debug |
| `yaazh-v1.0.3-fdroid-mapping.txt` | R8 de-obfuscation symbol map for `fdroid` release builds | Symbol Mapping |
| `yaazh-v1.0.3-full-mapping.txt` | R8 de-obfuscation symbol map for `full` release builds | Symbol Mapping |
| `SHA256SUMS.txt` | Sorted SHA-256 digests covering all `.apk` & `mapping.txt` files | Integrity Manifest |

Verify downloaded assets before installing:

```bash
sha256sum -c SHA256SUMS.txt --ignore-missing
adb install -r yaazh-v1.0.3-fdroid-arm64-v8a.apk
```

---

## Project Structure

```text
Yaazh/
├── app/                         # Application entry, MainActivity, Navigation, RemoteViews widgets, R8 rules, Baseline Profile
├── core/
│   ├── audio/                   # Media3 ExoPlayer, YaazhMediaSessionService, DSP, C++/JNI & LGPL FFmpeg 7.1.1 build
│   ├── common/                  # Coroutine dispatchers, formatters, URI/path validator
│   ├── database/                # Room database, DAOs, FTS4 tables, lyrics cache
│   ├── datastore/               # Preferences DataStore schemas & sources
│   ├── model/                   # Pure Kotlin domain models, enums, EQ presets, theme models
│   └── ui/                      # Shared Material 3 theme, adaptive components, vinyl/wave renderers, QR helper
├── data/                        # MediaStore/SAF scanner, audio tag reader/editor, M3U, LRCLIB client, repositories
├── domain/                      # Pure Kotlin repository interfaces & use cases
├── feature/
│   ├── equalizer/               # Multi-band Equalizer & audio effects UI
│   ├── home/                    # Personalized dashboard & Fetch Lyrics batch action
│   ├── library/                 # 13-category browser, folder exclusion, file actions
│   ├── player/                  # Now Playing screen, queue, synced/plain lyrics & editor
│   ├── playlist/                # Playlists CRUD & M3U import/export UI
│   ├── search/                  # Instant FTS4 search UI
│   └── settings/                # Appearance, Playback, Lyrics/LRCLIB, Widget & About screens
├── scripts/
│   └── build_ffmpeg_android.sh  # Reproducible LGPL-2.1+ FFmpeg 7.1.1 cross-compilation script
├── docs/
│   ├── ARCHITECTURE.md          # Detailed system architecture
│   ├── FDROID_SUBMISSION.md     # Clean-room F-Droid build recipe & submission checklist
│   ├── FFMPEG_LICENSING.md      # Enabled FFmpeg demuxers/decoders & LGPL compliance
│   ├── IMPLEMENTATION_PLAN.md   # Implementation milestones & module design
│   ├── lyrics.md                # Synced/cascading lyrics pipeline design
│   ├── performance.md           # Profiling, StrictMode, R8, & Baseline Profile guide
│   └── screenshots/             # App UI screenshots (Home, Library, Playlists, Settings)
├── fastlane/                    # F-Droid metadata, app icon, phone screenshots & changelogs
└── .github/workflows/           # GitHub Actions CI & signed Multi-ABI Release pipelines
```

---

## Building from Source

### Prerequisites

| Component | Version / Requirement |
| :--- | :--- |
| **JDK** | Java 21 (Temurin recommended; `compileOptions` Java 17) |
| **Gradle Wrapper** | `9.6.0` |
| **Android Gradle Plugin** | `9.5.3` |
| **Kotlin** | `2.2.10` (KSP `2.3.14`) |
| **Android SDK** | `compileSdk 37` (minor API 2), `targetSdk 36`, `minSdk 26` |
| **NDK & CMake** | Android NDK `27.3.13750724`, CMake `3.31.5` |
| **Build Tools** | `curl`, `tar`, `xz-utils`, `make` (for building FFmpeg) |

### Local Build & Verification

```bash
# 1. Clone the repository
git clone git@github.com:sureshsoudararajan/Yaazh.git
cd Yaazh

# 2. Cross-compile LGPL-2.1+ FFmpeg 7.1.1 for all 4 Android ABIs & stage jniLibs
chmod +x gradlew scripts/build_ffmpeg_android.sh
./scripts/build_ffmpeg_android.sh 7.1.1

# 3. Run unit tests, Android Lint, and build debug + R8 releaseLike APKs
./gradlew test lintDebug :app:lintFdroidDebug :app:lintFullDebug assembleDebug :app:assembleFdroidReleaseLike --no-daemon
```

> **Tip:** On constrained CI/dev machines, append `--max-workers=2` to keep Gradle peak memory usage low.

### Building Signed Multi-Architecture Releases Locally

```bash
export RELEASE_KEYSTORE_PATH="/absolute/path/to/yaazh-release.keystore"
export RELEASE_KEYSTORE_PASSWORD="your-keystore-password"
export RELEASE_KEY_ALIAS="your-key-alias"
export RELEASE_KEY_PASSWORD="your-key-password"

./gradlew :app:assembleRelease -PenableAbiSplits=true --no-daemon
./gradlew :app:assembleDebug --no-daemon
```

> **Maintainer donation handle (F-Droid verified):** Official releases include maintainer Suresh Soundararajan's UPI ID (`sureshsoundararajan18@ptyes`) in `gradle.properties` (also listed in `.github/FUNDING.yml` for GitHub Sponsors). Forks or custom builds can override or clear it cleanly at build time via `-PyaazhDeveloperUpiId=...` or the `YAAZH_DEVELOPER_UPI_ID` environment variable.

---

## CI/CD & GitHub Actions Secrets

- **Continuous Integration ([.github/workflows/ci.yml](.github/workflows/ci.yml)):** Runs on every push/PR to `main`. Validates the Gradle wrapper, sets up JDK 21 & Android SDK (`setup-android@v4`), installs NDK `27.3.13750724` + CMake `3.31.5`, caches Gradle & FFmpeg artifacts, executes all unit test suites (`test` across JVM + flavor modules) plus `lintDebug`, `:app:lintFdroidDebug`, and `:app:lintFullDebug`, and builds both `fdroid` and `full` `debug` APKs.
- **Automated Signed Releases ([.github/workflows/release.yml](.github/workflows/release.yml)):** Triggered by `v*` tag pushes or manual `workflow_dispatch`. Validates secrets & semver tag format, runs full unit tests + flavor lint, builds signed per-ABI + universal release APKs (`-PenableAbiSplits=true`) across `fdroid` and `full` flavors plus a universal `full` debug APK, verifies every release APK signature with `apksigner verify --print-certs`, packages per-flavor `mapping.txt` and `SHA256SUMS.txt`, and publishes the GitHub Release.
- **Required Repository Secrets (4):**
  - `RELEASE_KEYSTORE_BASE64`: Base64-encoded JKS/PKCS12 signing keystore (`base64 -w 0 yaazh-release.keystore`)
  - `RELEASE_KEYSTORE_PASSWORD`: Keystore password
  - `RELEASE_KEY_ALIAS`: Signing key alias inside the keystore
  - `RELEASE_KEY_PASSWORD`: Signing key password

---

## Key Dependencies & Licenses

| Library | Version | License | Purpose |
| :--- | :--- | :--- | :--- |
| [AndroidX Media3](https://developer.android.com/media/media3) | `1.11.1` | Apache-2.0 | ExoPlayer, MediaSessionService, Extractors |
| [FFmpeg](https://ffmpeg.org/) | `7.1.1` | LGPL-2.1-or-later | Tier 2 native audio demuxing & decoding |
| [Jetpack Compose BOM & Material 3](https://developer.android.com/compose) | `2026.11.01` / `1.5.0` | Apache-2.0 | Declarative Material 3 UI & dynamic theming |
| [Room](https://developer.android.com/training/data-storage/room) | `2.8.5` | Apache-2.0 | Local track DB, FTS4 search, lyrics cache |
| [Jetpack DataStore](https://developer.android.com/topic/libraries/architecture/datastore) | `1.3.0` | Apache-2.0 | Preferences & playback settings persistence |
| [Dagger Hilt](https://dagger.dev/hilt/) | `2.60.1` | Apache-2.0 | Compile-time dependency injection |
| [Coil 3](https://coil-kt.github.io/coil/) | `2.7.0` | Apache-2.0 | Async album art decoding & caching |
| [ProfileInstaller](https://developer.android.com/topic/performance/baselineprofiles) | `1.4.0` | Apache-2.0 | Startup & scroll Baseline Profile installation |
| [Robolectric](https://robolectric.org/) & [Turbine](https://github.com/cashapp/turbine) | `4.14.1` / `1.2.0` | MIT / Apache-2.0 | Unit, widget RemoteViews & Flow testing |

---

## Support & Project Docs

- **Support the Developer:** Sponsor ongoing open-source maintenance via [GitHub Sponsors](https://github.com/sponsors/sureshsoudararajan) or the in-app **About → Support Developer** screen.
- **Documentation:** [Changelog](CHANGELOG.md) · [Development Status](DEVELOPMENT_STATUS.md) · [Privacy Policy](PRIVACY.md) · [Security Policy](SECURITY.md) · [FFmpeg Licensing](docs/FFMPEG_LICENSING.md) · [Performance Guide](docs/performance.md) · [Architecture](docs/ARCHITECTURE.md)
- **Contributing:** See [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
- **License:** Distributed under the **GNU General Public License v3.0 or later** ([LICENSE](LICENSE)).
