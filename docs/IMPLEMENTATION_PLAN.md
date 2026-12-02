# Yaazh Implementation Plan

## Phase 1: Foundation (Current)
**Goal:** Establish the multi-module Gradle Kotlin DSL project, Hilt DI, Material 3 theme engine (12 presets + Light/Dark/System/AMOLED + dynamic color), bottom navigation shell (Home, Library, Search, Playlists, Settings), persistent mini-player bar shell, and baseline unit tests.

### Phase 1 Deliverables
1. Gradle version catalog (`gradle/libs.versions.toml`), `settings.gradle.kts`, root `build.gradle.kts`, `gradle.properties`.
2. Module scaffolding for `app`, `core:model`, `core:common`, `core:database`, `core:datastore`, `core:audio`, `core:ui`, `domain`, `data`, and `feature:*` (`home`, `library`, `player`, `search`, `playlist`, `equalizer`, `settings`).
3. Core domain models in `core:model` (`Song`, `Album`, `Artist`, `Playlist`, `AudioFormat`, `ThemeMode`, `ThemePreset`, `AppearancePreferences`, `PlaybackState`).
4. Material 3 theme system in `core:ui` supporting all 12 color presets, Light/Dark/System/AMOLED Black modes, dynamic color toggle, and custom accent color.
5. Jetpack DataStore persistence in `core:datastore` for appearance & playback preferences.
6. Navigation Compose shell with 5 primary destinations (`Home`, `Library`, `Search`, `Playlists`, `Settings`), edge-to-edge layout, and reactive mini-player host.
7. Verification: `./gradlew assembleDebug testDebugUnitTest lintDebug` passes cleanly.

---

## Phase 2: Audio Engine & FFmpeg Integration
- Configure Android NDK & CMake native build in `core:audio`.
- Build/integrate LGPL-compliant FFmpeg (`libavcodec`, `libavformat`, `libavutil`, `libswresample`) for Android ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and document codec/license matrix in `docs/FFMPEG_LICENSING.md`.
- Implement `AudioFormatDetector` (magic-byte + container probing), Media3 `ExoPlayer` engine, custom FFmpeg Media3 `AudioRenderer` / `Extractor`, `YaazhMediaSessionService` (`MediaLibraryService`), notification & lock-screen controls, headset/Bluetooth handling, and audio focus modes.
- Test with real generated/sample audio files across supported formats (MP3, WAV, FLAC, OGG, Opus, AAC/M4A, ALAC, AIFF, WMA, WV, APE, TTA, AC3, E-AC3, MKA, CAF, etc.) and corrupted files.

## Phase 3: Music Library & Room Database
- Room entities, DAOs, indexes, FTS4/FTS5 search, relations, and migration strategy in `core:database`.
- `MediaStore` audio scanner + Storage Access Framework (SAF) folder scanner + excluded folders + incremental change detection + duplicate detection + missing file cleanup + database rebuild.
- Category views in `feature:library` (All Songs, Albums, Artists, Albums by Artist, Genres, Folders, Recently Added, Recently Played, Most Played, Favorites, Downloads, Large Audio Files).

## Phase 4: Player Interface & Queue Management
- Full-screen Now Playing (`Standard` and `Minimal` layouts) with dynamic palette extraction from artwork, seek bar, favorite, shuffle/repeat, queue management (reorder, play next, add, remove, clear, save as playlist), and enhanced persistent MiniPlayer.

## Phase 5: Equalizer & Advanced Audio Effects
- Gapless playback verification, dual-player/DSP crossfade, fade in/out, ReplayGain (`TRACK`/`ALBUM`), safe volume boost, playback speed (0.5x–3.0x) & pitch, mono mode, balance control, skip silence, sleep timer, shake-to-skip.
- Android `Equalizer` (5/10-band capability detection), `BassBoost`, `Virtualizer`, `LoudnessEnhancer`, 14 built-in presets + custom preset CRUD in `feature:equalizer`.

## Phase 6: Playlists, Search, Lyrics & Metadata Editor
- Playlist CRUD, drag-and-drop reorder, M3U/M3U8 import/export, smart playlists.
- Instant local search with history, suggestions, sorting & filtering.
- Offline LRC synchronized + plain text lyrics viewer, auto-scroll, font size, local `.lrc` discovery, manual editor.
- Tag reader/writer (`ID3`, `Vorbis Comments`, `MP4`) with explicit confirmation dialog and SAF/MediaStore write-request compliance.

## Phase 7: Customization, Widgets, Shortcuts & Statistics
- Full appearance customization (home sections, hidden categories, artwork shape, grid columns, list density, blur/animations).
- Glance/RemoteViews Compact & Large Home Screen Widgets + App Shortcuts (`Search`, `Favorites`, `Recently Played`).
- Playback statistics & storage usage dashboard.

## Phase 8: Optimization & Security Hardening
- R8 rules, strict memory/FD leak audit, thumbnail caching optimization, battery/wake-lock audit, corrupted media & permission revocation resilience.

## Phase 9: Testing, Open-Source Documentation & CI/CD
- Comprehensive unit + instrumentation/integration test suite, accessibility pass, license audit, `README.md`, `LICENSE`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `SECURITY.md`, `CHANGELOG.md`, `PRIVACY.md`, `fastlane/`, `.github/workflows/`.
