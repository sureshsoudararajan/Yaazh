# Yaazh Architecture Specification

## 1. Overview
**Yaazh** is a fully offline, privacy-first, open-source Android music player built with Kotlin, Jetpack Compose (Material 3), Clean Architecture + MVVM, AndroidX Media3 ExoPlayer, and native FFmpeg (`libavcodec`/`libavformat`/`libswresample`) decoder integration.

- **Package Name:** `com.sureshsoudararajan.yaazh`
- **License:** GPL-3.0-or-later (with documented LGPL/GPL compliance for FFmpeg codecs)
- **Min SDK:** 26 (Android 8.0)
- **Target / Compile SDK:** 36 / 37 (Android 16/17)

## 2. Multi-Module Structure

```
Yaazh/
├── app/                      # Application entry, MainActivity, NavHost, App Widgets, Shortcuts, R8 rules
├── core/
│   ├── model/                # Pure Kotlin domain models & enums (Song, Album, AudioFormat, ThemePreset, etc.)
│   ├── common/               # Coroutine dispatchers, Result wrappers, path validators, formatters
│   ├── database/             # Room database, entities, DAOs, relations, FTS/indexes, migrations
│   ├── datastore/            # Jetpack DataStore preferences (theme, playback, audio, library, UI)
│   ├── audio/                # Media3 ExoPlayer, MediaSessionService, FFmpeg JNI bridge, AudioEffects, Tag/LRC parser
│   └── ui/                   # Material 3 Design System, 12 color presets, AMOLED Black, MiniPlayer, shared components
├── domain/                   # Repository interfaces & pure business UseCases
├── data/                     # Repository implementations, MediaStore/SAF scanners, M3U/M3U8, stats
├── feature/
│   ├── home/                 # Home dashboard with customizable sections
│   ├── library/              # Songs, Albums, Artists, Genres, Folders, Favorites, Downloads, Large files
│   ├── player/               # Now Playing (Standard & Minimal), Queue sheet, Lyrics, Metadata Editor
│   ├── search/               # Instant local search, history, filters
│   ├── playlist/             # Manual & Smart playlists, M3U/M3U8 import/export, drag-reorder
│   ├── equalizer/            # 5/10-band EQ, Presets, BassBoost, Virtualizer, Loudness, Balance, ReplayGain
│   └── settings/             # Categorized Settings + About + Decoder Diagnostics + License notices
├── docs/                     # Architecture, Implementation Plan, Licensing & Codec Matrix, Privacy
├── fastlane/                 # F-Droid / store metadata
└── .github/workflows/        # CI/CD: debug/release APK, unit tests, lint
```

## 3. Clean Architecture & Data Flow

```
UI (Compose Screens + ViewModels)
        │  StateFlow<UiState> / Events
        ▼
Domain Layer (UseCases + Repository Interfaces)
        │
        ▼
Data Layer (Repositories, MediaStore, SAF, M3U, Stats)
   ├── core:database (Room)
   ├── core:datastore (Preferences DataStore)
   └── core:audio (Media3 + FFmpeg + Android AudioEffects)
```

## 4. Modular Audio Engine (`core:audio`)

### Decoder Selection Pipeline
1. **Format Probe (`AudioFormatDetector`):** Inspects magic bytes/headers (and MIME/extension fallback) to identify container & codec (`MP3`, `AAC`, `M4A`, `WAV`, `FLAC`, `OGG`, `OPUS`, `WMA`, `AIFF`, `ALAC`, `AMR`, `APE`, `WV`, `TTA`, `AC3`, `EAC3`, `DTS`, `DSF`/`DFF`, `MKA`, `CAF`).
2. **Tier 1 — Native Android / Media3 Platform & Built-in Extractors:** MP3, AAC, M4A (AAC), WAV (PCM), FLAC, OGG Vorbis, Opus, AMR. Supports audio offload where hardware supports it and avoids unnecessary transcoding.
3. **Tier 2 — FFmpeg JNI Decoder (`libavformat` + `libavcodec` + `libswresample`):** Custom Media3 `RenderersFactory` / `Renderer` + `MediaSource` / `DataSource` bridge using FFmpeg C/JNI decoding to PCM (`16-bit`, `24-bit` packed/float, or `32-bit float` preserving source resolution up to device sink capability) for formats not reliably decoded natively on all Android devices (`ALAC`, `WMA`, `AIFF`, `APE`, `WV`, `TTA`, `AC3`, `EAC3`, `DTS`, `DSD` -> high-rate PCM, `MKA`, `CAF`).
4. **Error Handling:** Surfaces explicit `AudioDecoderException` codes (unsupported codec, corrupted container, missing file, permission revoked) with user-readable diagnostics rather than silent failures.

### Playback & DSP Chain
- **MediaSessionService:** Background playback, notification artwork/actions, lock screen controls, Bluetooth/wired media buttons, Android Auto `MediaLibraryService` browse tree.
- **Gapless Playback:** Media3 playlist pre-buffering + sample-accurate transition.
- **Crossfade & Fade In/Out:** Dual-player or custom `AudioProcessor` crossfade mixer with configurable duration.
- **Audio Effects:** `AudioProcessor` pipeline for ReplayGain, channel balance, mono downmix, volume boost (soft-limited to prevent clipping), speed/pitch (`SonicAudioProcessor`), and skip-silence, paired with Android `Equalizer`, `BassBoost`, `Virtualizer`, and `LoudnessEnhancer` bound to the active audio session ID (with explicit device capability detection).

## 5. Security, Privacy & Reliability
- Zero `INTERNET` permission in release builds unless explicitly justified (Yaazh operates 100% offline with zero network calls, zero telemetry, zero ads).
- Strict path validation and SAF `takePersistableUriPermission` handling.
- Corrupted media protection in both Media3 and native FFmpeg JNI (bounds checking, safe resource teardown via `try/finally` and `Closeable`).
- Explicit confirmation dialog before writing any file metadata (`ID3`, `Vorbis Comments`, `MP4` atoms) via SAF / `MediaStore.createWriteRequest`.
