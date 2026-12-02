# Yaazh

**Yaazh** is an open-source, privacy-first, offline-first Android music player built with Kotlin, Jetpack Compose, Material 3, AndroidX Media3 ExoPlayer, and native LGPL-2.1+ FFmpeg integration.

Repository: https://github.com/sureshsoudararajan/Yaazh

## Highlights
- **Offline-First & Privacy-Friendly:** Zero accounts, zero ads, zero telemetry/analytics. Audio scanning and playback run 100% offline; `INTERNET` is used solely when you enable or trigger online **LRCLIB** lyrics lookups.
- **Extensive Format Compatibility:**
  - **Media3 Native Tier:** MP3, AAC, M4A, WAV, FLAC, OGG Vorbis, Opus, AMR.
  - **Native FFmpeg (`libavformat` / `libavcodec` / `libswresample`) Tier:** WMA (`wmav1`/`wmav2`/`wmapro`/`wmalossless`), AIFF, ALAC, APE (Monkey's Audio), WavPack (`wv`), TTA, AC-3, E-AC-3, DTS, DSD (`DSF`/`DFF` -> PCM), Matroska Audio (`MKA`), Core Audio Format (`CAF`), compiled with `-O3` and ARM NEON optimizations.
- **Advanced Audio Engine:** Gapless playback, configurable crossfade, fade-in/out on pause, ReplayGain (`Track` / `Album`), soft-limited safe volume boost, channel balance, mono downmix, playback speed (`0.5x–3.0x`) & pitch, skip silence, sleep timer, shake-to-skip, Media3 lock-screen & notification controls, and Bluetooth audio support.
- **Equalizer & Effects:** 5/10-band hardware equalizer (device-dependent), 14 built-in presets + custom preset CRUD, Bass Boost, Virtualizer, Loudness Enhancer.
- **Library & Organization:** MediaStore + Storage Access Framework (SAF) folder scanning, incremental & rebuilt DB scans, duplicate detection, excluded folders, 13 library categories, file rename & optional All Files Access deletion, Room FTS4 instant search (synchronous IME input), playlists & smart playlists, M3U/M3U8 import & export.
- **Lyrics & Tag Editor:**
  - Strict local-first pipeline (Cache -> Embedded ID3 `SYLT`/`USLT`, FLAC Vorbis, MP4 `©lyr` with site-promo watermark filtering -> Local `.lrc`/`.txt` sidecars -> optional [LRCLIB](https://lrclib.net) API).
  - Cleaned metadata normalization and automatic 3-pass LRCLIB fallback (`Title + Artist` -> `Title alone` -> `First two words`) with strict duration & version verification.
  - Synchronized LRC scrolling paused only on manual user drag, adjustable font size, fullscreen mode, `.lrc` picker, paste/manual editor, manual LRCLIB search dialog, and a **Fetch Lyrics** shortcut on Home.
  - ID3v2 / FLAC / MP4 metadata & artwork editor with explicit write confirmation.
- **Material 3 Customization & Home Widgets:**
  - 12 color presets, Light / Dark / System / AMOLED Black modes, Dynamic Color (Material You), custom accent/background colors, **10+** rotational/vinyl artwork styles, **5+** progress/waveform bar styles, Standard & Minimal Now Playing layouts with dynamic artwork palette extraction.
  - Direct native `AppWidgetProvider` **Compact** & **Large** home-screen widgets with artwork thumbnails, format badge, playback controls, 4 widget themes (`Theme Match`, `Dark Glass`, `AMOLED Black`, `Primary Tint`), corner radius (`0–32 dp`), and background transparency (`1%–100%`).
  - Redesigned Settings & About experience with UPI QR sponsor card and app shortcuts.

## Architecture
Multi-module Clean Architecture + MVVM:
- `app` — Navigation shell, permissions coordinator, direct `RemoteViews` home-screen widgets, app shortcuts, ART baseline profile, and R8 configuration
- `core:model` / `core:common` — Pure Kotlin domain models, formatters, path validation
- `core:database` — Room database, entities, FTS4 search, foreign keys, transactions
- `core:datastore` — Jetpack DataStore preferences
- `core:audio` — Media3 ExoPlayer, `MediaLibraryService`, C++ JNI FFmpeg bridge (`-O3`), `YaazhAudioProcessor` DSP, `AudioEffectsController`
- `core:ui` — Material 3 theme engine & reusable components
- `domain` / `data` — Repository contracts & implementations, MediaStore/SAF scanners, M3U/LRC/LRCLIB/Tag parsers
- `feature:*` — `home`, `library`, `player`, `search`, `playlist`, `equalizer`, `settings`

Documentation:
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- [docs/lyrics.md](docs/lyrics.md)
- [docs/performance.md](docs/performance.md)
- [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)
- [PRIVACY.md](PRIVACY.md)
- [CHANGELOG.md](CHANGELOG.md)

## Building from Source
1. Ensure Android SDK (Compile SDK 37 / Target SDK 36 / Min SDK 26), NDK r27 (`27.3.13750724`), and CMake `3.31.5` are installed.
2. Build LGPL FFmpeg shared libraries for Android ABIs:
   ```bash
   ./scripts/build_ffmpeg_android.sh 7.1.1
   ```
3. Run unit tests, lint, and build APKs (`releaseLike` builds an R8-minified APK signed with debug keys for profiling):
   ```bash
   ./gradlew testDebugUnitTest :core:model:test :core:common:test lintDebug assembleDebug assembleReleaseLike
   ```

## Signed GitHub Releases
Tagging `v*` (e.g., `v1.0.0`) runs [`.github/workflows/release.yml`](.github/workflows/release.yml), which verifies tests & lint, signs R8-minified per-architecture (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and universal APKs using the repository's 4 signing secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`), and publishes release APKs, debug APKs, R8 mapping, and `SHA256SUMS.txt` to GitHub Releases.

## License
Licensed under **GNU GPL-3.0-or-later**. See [LICENSE](LICENSE) and [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md).
