# Yaazh

**Yaazh** is an open-source, privacy-first, 100% offline Android music player built with Kotlin, Jetpack Compose, Material 3, AndroidX Media3 ExoPlayer, and native LGPL-2.1+ FFmpeg integration.

Repository: https://github.com/sureshsoudararajan/Yaazh

## Highlights
- **100% Offline & Privacy-Friendly:** Zero internet permission (`INTERNET` is never requested), zero ads, zero telemetry, zero accounts.
- **Extensive Format Compatibility:**
  - **Media3 Native Tier:** MP3, AAC, M4A, WAV, FLAC, OGG Vorbis, Opus, AMR.
  - **Native FFmpeg (`libavformat` / `libavcodec` / `libswresample`) Tier:** WMA (`wmav1`/`wmav2`/`wmapro`/`wmalossless`), AIFF, ALAC, APE (Monkey's Audio), WavPack (`wv`), TTA, AC-3, E-AC-3, DTS, DSD (`DSF`/`DFF` -> PCM), Matroska Audio (`MKA`), Core Audio Format (`CAF`).
- **Advanced Audio Engine:** Gapless playback, configurable crossfade, fade-in/out, ReplayGain (`Track` / `Album`), soft-limited safe volume boost, channel balance, mono downmix, playback speed (`0.5x–3.0x`) & pitch, skip silence, sleep timer.
- **Equalizer & Effects:** 5/10-band hardware equalizer (device-dependent), 14 built-in presets + custom preset CRUD, Bass Boost, Virtualizer, Loudness Enhancer.
- **Library & Organization:** MediaStore + Storage Access Framework (SAF) folder scanning, incremental scan, duplicate detection, excluded folders, 13 library categories, Room FTS4 instant search, playlists & smart playlists, M3U/M3U8 import & export.
- **Lyrics & Metadata:** Embedded + sidecar `.lrc` synchronized lyrics with auto-scroll & manual editing; ID3v2 & FLAC Vorbis Comments tag editor with explicit write confirmation.
- **Material 3 Customization:** 12 color presets, Light/Dark/System/AMOLED Black modes, Dynamic Color (Material You), Standard & Minimal Now Playing layouts with dynamic artwork palette, Glance compact & large home-screen widgets, app shortcuts.

## Architecture
Multi-module Clean Architecture + MVVM:
- `app` — Navigation shell, Glance widgets, app shortcuts, R8 configuration
- `core:model` / `core:common` — Pure Kotlin domain models, formatters, path validation
- `core:database` — Room database, entities, FTS4 search, foreign keys, transactions
- `core:datastore` — Jetpack DataStore preferences
- `core:audio` — Media3 ExoPlayer, `MediaLibraryService`, C++ JNI FFmpeg bridge, `YaazhAudioProcessor` DSP, `AudioEffectsController`
- `core:ui` — Material 3 theme engine & reusable components
- `domain` / `data` — Repository contracts & implementations, MediaStore/SAF scanners, M3U/LRC/Tag parsers
- `feature:*` — `home`, `library`, `player`, `search`, `playlist`, `equalizer`, `settings`

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md) for details.

## Building from Source
1. Ensure Android SDK (Compile SDK 37 / Target SDK 36), NDK r27+, and CMake 3.31+ are installed.
2. Build LGPL FFmpeg shared libraries for Android ABIs:
   ```bash
   ./scripts/build_ffmpeg_android.sh 7.1.1
   ```
3. Build & test:
   ```bash
   ./gradlew assembleDebug testDebugUnitTest lintDebug
   ```

## License
Licensed under **GNU GPL-3.0-or-later**. See [LICENSE](LICENSE) and [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md).
