# Yaazh Architecture Specification

## 1. Overview
**Yaazh** is an offline-first, privacy-first, open-source Android music player built with Kotlin, Jetpack Compose (Material 3), Clean Architecture + MVVM, AndroidX Media3 ExoPlayer, and native FFmpeg (`libavcodec`/`libavformat`/`libswresample`) decoder integration.

- **Package Name:** `com.sureshsoudararajan.yaazh`
- **License:** GPL-3.0-or-later (with documented LGPL-2.1+ compliance for FFmpeg codecs)
- **Min SDK:** 26 (Android 8.0)
- **Target / Compile SDK:** 36 / 37 (Android 16/17)

## 2. Multi-Module Structure

```
Yaazh/
├── app/                      # Application entry, MainActivity, NavHost, Native RemoteViews Widgets, Shortcuts, ART profile, R8 rules
├── core/
│   ├── model/                # Pure Kotlin domain models & enums (Song, Album, AudioFormat, ThemePreset, etc.)
│   ├── common/               # Coroutine dispatchers, Result wrappers, path validators, formatters
│   ├── database/             # Room database, entities, DAOs, relations, FTS4/indexes, migrations
│   ├── datastore/            # Jetpack DataStore preferences (theme, playback, audio, library, widget customization)
│   ├── audio/                # Media3 ExoPlayer, MediaLibraryService, C++ JNI FFmpeg bridge, AudioEffects, Tag/LRC parser
│   └── ui/                   # Material 3 Design System, 12 color presets, AMOLED Black, MiniPlayer, shared components
├── domain/                   # Repository interfaces & pure business UseCases
├── data/                     # Repository implementations, MediaStore/SAF scanners, M3U/LRC/LRCLIB, stats
├── feature/
│   ├── home/                 # Home dashboard, top Search entry, Fetch Lyrics shortcut, customizable carousels
│   ├── library/              # Songs, Albums, Artists, Genres, Folders, Favorites, Downloads, Large files
│   ├── player/               # Now Playing (Standard/Minimal, 10+ art & 5+ wave styles), Queue, Lyrics, Tag Editor
│   ├── search/               # Instant FTS4 local search with synchronous TextFieldValue input, history & filters
│   ├── playlist/             # Manual & Smart playlists, M3U/M3U8 import/export, drag-reorder
│   ├── equalizer/            # 5/10-band EQ, Presets, BassBoost, Virtualizer, Loudness, Balance, ReplayGain
│   └── settings/             # Categorized Settings + Appearance + Widget Customization + About/UPI QR + Diagnostics
├── docs/                     # Architecture, Lyrics, Performance, Implementation Plan, FFmpeg Licensing
├── fastlane/                 # F-Droid / store metadata & changelogs
└── .github/workflows/        # CI (`ci.yml`) & Signed Release (`release.yml`) workflows
```

## 3. Clean Architecture & Data Flow

```
UI (Compose Screens + ViewModels)
        │  StateFlow<UiState> / Events
        ▼
Domain Layer (UseCases + Repository Interfaces)
        │
        ▼
Data Layer (Repositories, MediaStore, SAF, M3U, LRCLIB, Stats)
   ├── core:database (Room)
   ├── core:datastore (Preferences DataStore)
   └── core:audio (Media3 + FFmpeg + Android AudioEffects)
```

## 4. Modular Audio Engine (`core:audio`)

### Decoder Selection Pipeline
1. **Format Probe (`AudioFormatDetector`):** Inspects magic bytes/headers (and MIME/extension fallback) to identify container & codec (`MP3`, `AAC`, `M4A`, `WAV`, `FLAC`, `OGG`, `OPUS`, `WMA`, `AIFF`, `ALAC`, `AMR`, `APE`, `WV`, `TTA`, `AC3`, `EAC3`, `DTS`, `DSF`/`DFF`, `MKA`, `CAF`).
2. **Tier 1 — Native Android / Media3 Platform & Built-in Extractors:** MP3, AAC, M4A (AAC), WAV (PCM), FLAC, OGG Vorbis, Opus, AMR. Supports audio offload where hardware supports it.
3. **Tier 2 — FFmpeg JNI Decoder (`libavformat` + `libavcodec` + `libswresample`):** Compiled with `-O3` and ARM NEON (`arm64-v8a` / `armeabi-v7a`). Custom Media3 `RenderersFactory` / `Renderer` + `MediaSource` / `DataSource` bridge decodes `ALAC`, `WMA`, `AIFF`, `APE`, `WV`, `TTA`, `AC3`, `EAC3`, `DTS`, `DSD` -> high-rate PCM, `MKA`, and `CAF`.
4. **Error Handling:** Surfaces explicit `AudioDecoderException` codes with user-readable diagnostics.

### Playback, DSP & Home Widgets
- **MediaSessionService:** Background playback, notification artwork/actions, lock screen controls, Bluetooth/Nearby Devices handling (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` on Android 12+), and Android Auto `MediaLibraryService` browse tree.
- **Audio Effects:** Custom `AudioProcessor` pipeline for ReplayGain, channel balance, mono downmix, soft-limited volume boost, speed/pitch (`SonicAudioProcessor`), and skip-silence, paired with Android `Equalizer`, `BassBoost`, `Virtualizer`, and `LoudnessEnhancer`.
- **Direct Native Widgets (`app/widget/YaazhWidgets.kt`):** `AppWidgetProvider` + `RemoteViews` (`widget_live_compact.xml` / `widget_live_large.xml` + `initialLayout` placeholders) updated synchronously via `AppWidgetManager` with customizable theme styles, corner radius (`0–32 dp`), and transparency (`1%–100%`).

## 5. Security, Privacy & Reliability
- Offline-first by default with zero telemetry, ads, or analytics; `INTERNET` is restricted solely to optional user-triggered LRCLIB lyrics queries (`docs/lyrics.md`).
- Strict path validation, SAF `takePersistableUriPermission`, and optional All Files Access handling.
- Corrupted media protection in Media3 & FFmpeg JNI and strict main-thread avoidance (`docs/performance.md`).
- Explicit confirmation dialog before writing file metadata (`ID3`, `Vorbis Comments`, `MP4` atoms).
