# Yaazh Implementation Plan & Release Status

All 9 implementation phases plus `v1.0.0–v1.0.3` polish, F-Droid flavor isolation, and stability/audit fixes are complete:

## 1. Foundation (`app`, `core:*`, `domain`, `data`, `feature:*`)
- Gradle Kotlin DSL + Version Catalog (`gradle/libs.versions.toml`), Hilt DI, Material 3 theme engine (12 presets, Light / Dark / System / AMOLED Black, Material You dynamic color, custom colors), bottom navigation shell (`Home`, `Library`, `Playlists`, `Settings`) with top Search entry and Fetch Lyrics shortcut, persistent `MiniPlayerBar`, and DataStore preferences.

## 2. Audio Engine & Native FFmpeg (`core:audio`)
- Media3 ExoPlayer `1.11.1` + LGPL-2.1+ FFmpeg `7.1.1` (`libavcodec`, `libavformat`, `libavutil`, `libswresample`) compiled with `-O3` and ARM NEON SIMD across `arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86` (`docs/FFMPEG_LICENSING.md`).
- `AudioFormatDetector`, `YaazhFfmpegMediaSource` (bounded async IO buffering + synchronized native teardown), `YaazhFfmpegAudioRenderer`, `YaazhMediaSessionService`, windowed playback queues, lazy persisted `AudioEffectsController`, Nearby Devices Bluetooth/headset routing, and decoder diagnostics.

## 3. Music Library, Database & Search (`core:database`, `data`, `feature:home`, `feature:library`, `feature:search`)
- Room database with FTS4 search, foreign-key cascades, and `MusicLibraryScanner` (`MediaStore` + SAF recursive scanning, incremental delta detection, excluded folders, duplicate detection).
- 13 library categories, file rename & delete, optional All Files Access dialog, and lag-free synchronous `TextFieldValue` search.

## 4. Player Interface, Equalizer & Lyrics (`feature:player`, `feature:equalizer`)
- **12** rotational/vinyl artwork styles, **6** wave/progress bar styles (lifecycle-gated and frame-throttled), `Standard` & `Minimal` Now Playing layouts, dynamic artwork Palette tinting & blur toggle, Queue management, speed/pitch controls, Sleep Timer, ReplayGain, crossfade, 5/10-band Equalizer, 14 built-in presets + custom presets.
- Local-first lyrics pipeline with ID3/Vorbis/MP4 embedded reading, promo watermark skipping, `.lrc`/`.txt` sidecars, cascading 3-pass LRCLIB lookup (`docs/lyrics.md`), user-drag-only sync pause (`collectIsDraggedAsState`), and non-destructive ID3v2 (MP3) / Vorbis Comment (FLAC) metadata editor.

## 5. Widgets, Performance & Signed Release CI/CD
- Direct native `AppWidgetProvider` (`RemoteViews`) Compact & Large widgets with `initialLayout` / `previewLayout`, 4 styles, `0–32 dp` radius, and `1%–100%` transparency.
- Main-thread I/O offloading, Compose stability configuration, `releaseLike` build type, R8 keep rules, `baseline-prof.txt` + `androidx.profileinstaller` (`docs/performance.md`).
- Automated GitHub Actions CI & tag-triggered signed release pipeline (`.github/workflows/ci.yml`, `.github/workflows/release.yml`), Fastlane metadata, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, and `CHANGELOG.md`.
