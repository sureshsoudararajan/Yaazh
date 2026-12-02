# Changelog

All notable changes to Yaazh will be documented in this file.

## [1.0.0-alpha] - 2026-12-01
### Added
- **Phase 1 (Foundation):** Multi-module Clean Architecture + MVVM project structure (`app`, `core:*`, `domain`, `data`, `feature:*`), Gradle Kotlin DSL + Version Catalog, Hilt DI, Material 3 theme engine with 12 color presets, Light/Dark/System/AMOLED Black modes, Dynamic Color, edge-to-edge navigation shell, DataStore persistence, and baseline unit tests.
- **Phase 2 (Audio Engine & FFmpeg):** Integrated Media3 ExoPlayer 1.11.1 + cross-compiled LGPL-2.1+ FFmpeg 7.1.1 (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) across `arm64-v8a`, `armeabi-v7a`, `x86_64`, and `x86`, C++ JNI `AVIOContext` streaming bridge, `YaazhFfmpegMediaSource`, `YaazhFfmpegAudioRenderer`, `AudioFormatDetector`, `YaazhAudioProcessor` (ReplayGain, soft-limited volume boost, channel balance, mono downmix, fade-in/out), `AudioEffectsController`, `YaazhMediaSessionService`, and decoder diagnostics.
- **Phase 3 (Music Library & Room):** Room database (`YaazhDatabase`) with FTS4 search, foreign-key cascades, indexes, `MusicLibraryScanner` (MediaStore + SAF recursive folder scanning, incremental updates, duplicate detection), repository implementations, and Home/Library UI screens with 13 categories and batch actions.
- **Phase 4 (Player Interface & Queue):** Full-screen Now Playing (`Standard` & `Minimal` layouts) with dynamic Palette extraction from album artwork, queue manager (reorder, remove, clear, save as playlist), speed (`0.5x–3.0x`) & pitch controls, sleep timer, and persistent MiniPlayer.
- **Phase 5 (Equalizer & Audio Effects):** 5/10-band equalizer (capability-aware), 14 built-in presets + custom preset CRUD, Bass Boost, Virtualizer, Loudness Enhancer, balance, mono mode, ReplayGain, soft-limited volume boost, crossfade, and skip silence.
- **Phase 6 (Playlists, Search, Lyrics & Metadata):** Playlists + smart rule playlists, M3U/M3U8 import & export, FTS4 local search with history & format filtering, synchronized LRC + plain lyrics viewer/editor, and ID3v2/FLAC Vorbis Comments tag editor with explicit write confirmation.
- **Phase 7 (Customization, Widgets & Stats):** Home section & library category visibility customization, Glance Compact & Large home-screen widgets, app shortcuts (`Search`, `Favorites`, `Recently Played`), and playback/storage statistics.
- **Phase 8 & 9 (Optimization, Open Source & CI/CD):** R8 ProGuard rules (`14 MB` minified release APK), zero `INTERNET` / `ACCESS_NETWORK_STATE` permissions, GPL-3.0-or-later license, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, Fastlane metadata, and GitHub Actions CI/Release workflows.
