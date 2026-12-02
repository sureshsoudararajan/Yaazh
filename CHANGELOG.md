# Changelog

All notable changes to Yaazh are documented in this file.

## [1.0.0] - 2026-12-02 (Initial Release)

### Added
- **Multi-Module Architecture & UI:**
  - Clean Architecture + MVVM modules (`app`, `core:*`, `domain`, `data`, `feature:*`) with Hilt DI, Room FTS4, and Jetpack DataStore.
  - Material 3 UI with 12 color presets, Light / Dark / System / AMOLED Black modes, Dynamic Color (Material You), custom accent/background support, and fast predictive-back/navigation transitions.
  - Home dashboard with inline top Search bar shortcut, **Fetch Lyrics** library batch shortcut, customizable visible sections, and quick access cards.
  - Redesigned About & Support Developer screens featuring UPI QR sponsor support.
- **Audio Playback & Native FFmpeg Engine:**
  - Media3 ExoPlayer 1.11.1 + cross-compiled LGPL-2.1+ FFmpeg 7.1.1 (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) supporting MP3, AAC, M4A, WAV, FLAC, OGG, Opus, AMR, WMA, AIFF, ALAC, APE, WavPack, TTA, AC-3, E-AC-3, DTS, DSD (`DSF`/`DFF`), MKA, and CAF.
  - Built with `-O3` optimizations and ARM NEON SIMD support (`arm64-v8a` / `armeabi-v7a`).
  - `YaazhMediaSessionService` notification & lock-screen media controls, gapless playback, crossfade, fade-in/out on pause, ReplayGain, soft-limited volume boost, balance, mono mode, speed (`0.5x–3.0x`) & pitch, skip silence, sleep timer, shake-to-skip, decoder diagnostics, and 5/10-band equalizer with 14 presets + custom presets.
- **Library Management, Permissions & Search:**
  - Fast incremental MediaStore + Storage Access Framework (SAF) scanning, 13 library categories, duplicate detection, file rename & direct delete, and M3U/M3U8 playlist import/export.
  - Startup permission popups for Music & Audio, Notifications, Nearby Devices (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` on Android 12+), and optional All Files Access.
  - Instant Room FTS4 search with synchronous local text field handling (fixing fast-typing IME cursor jumps) and format filters.
- **Now Playing Customization, Lyrics & Tag Editor:**
  - **10+** rotational/vinyl artwork player styles, **5+** wave/progress bar styles, `Standard` & `Minimal` layouts, and dynamic Palette tinting.
  - Local-first synchronized & plain lyrics pipeline: Room cache (7-day negative TTL, permanent manual picks), ID3 `SYLT`/`USLT`, FLAC Vorbis, MP4 `©lyr` (filtering site promotional watermarks), same-folder `.lrc`/`.txt` sidecars, and opt-in **LRCLIB** online lookup with metadata tag cleanup and cascading 3-pass fallback (`Title + Artist` → `Title alone` → `First two words`).
  - User-drag-aware lyrics auto-scroll (`collectIsDraggedAsState`), `.lrc` file picker, paste/manual edit dialog, fullscreen view, adjustable font size, and prominent **Get Lyrics**, **Add .LRC**, and **Paste Lyric** actions.
  - ID3v2 / FLAC / MP4 metadata & artwork editor (offloaded to `Dispatchers.IO`).
- **Home Screen Widgets:**
  - Direct native `AppWidgetProvider` + `RemoteViews` **Compact** and **Large** player widgets (bypassing background WorkManager restrictions) with album artwork thumbnails, audio format badge, Play/Pause/Previous/Next controls, 4 widget themes, corner radius (`0–32 dp`), and `1%–100%` background transparency slider.
- **Performance, R8 & CI/CD:**
  - Eliminated main-thread I/O and Home playback-tick recompositions; added Compose stability config, debug-only `StrictMode`, `releaseLike` build variant, hardened ProGuard/R8 rules, and `baseline-prof.txt` + `androidx.profileinstaller`.
  - Automated GitHub Actions CI & signed Release workflows (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) and GPL-3.0-or-later compliance docs.
