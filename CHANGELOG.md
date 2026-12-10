# Changelog

All notable changes to **Yaazh** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [1.0.2] - 2026-12-10

Major stability, playback reliability, battery optimization, non-destructive metadata/database handling, settings wiring, and release hardening update for **Yaazh**.

### Fixed
- **Playback Hang & MediaSession Lifecycle (`YaazhMediaSessionService`, `PlaybackController`):**
  - Removed the redundant `onStartCommand()` override in `YaazhMediaSessionService` that triggered an infinite `startForegroundService()` / `NotificationProvider` update loop during playback.
  - Added `onServiceCreated()` / `onServiceDestroyed()` lifecycle synchronization and `ContextCompat.startForegroundService()` fallback in `PlaybackController`.
  - Windowed active ExoPlayer `MediaItem` slices (`±50` tracks around the playing index with lazy edge prefetch/trimming and background-thread shuffle reordering), cancelled superseded `playSongs()` jobs, and served `MediaLibrarySession.onGetChildren()` pages via `PlaybackController.getQueueChildrenPage()`.
  - Propagated `updateSongInQueue()` edits to active `ExoPlayer` items via `replaceMediaItem()`, reset crossfade gain reliably on seeks and disabled crossfade, forced strictly negative synthetic IDs in `playExternalUri()` to prevent `SQLiteConstraintException` foreign-key crashes, and guarded `recordPlayback()` / `addListeningTime()` when tracks are missing.
- **Native FFmpeg & Audio Effects (`YaazhFfmpegMediaSource`, `AudioEffectsController`):**
  - Offloaded FFmpeg PCM decoding and seeking onto `Dispatchers.IO` using a bounded chunk queue (`16 KB × 24`) and synchronized native session cleanup via `nativeSessionLock`.
  - Propagated `DataSource` read errors as `AVERROR(EIO)` instead of `AVERROR_EOF`, and converted 4-byte UTF-8 metadata tags cleanly via UTF-16 JNI strings.
  - Queried `AudioEffect.queryEffects()` and lazily attached/released `Equalizer`, `BassBoost`, `Virtualizer`, and `LoudnessEnhancer` only when enabled, with synchronous cleanup on `PlaybackController.release()` and persisted restore across app restarts.
- **Settings Wiring & Battery Optimization:**
  - Wired `gaplessPlayback` (`pauseAtEndOfMediaItems`), smooth `fadeInOutOnPause` volume ramps, `headsetBehavior` (`setHandleAudioBecomingNoisy` + `AudioDeviceCallback` ignoring already-connected headsets), `rememberLastPosition` / `resumeOnStartup` queue restoration, lifecycle-gated accelerometer `shakeToSkipEnabled`, and `blurEffectsEnabled` frosted artwork backdrops (`Modifier.blur` on Android 12+ / downscaled ambient glow pre-31).
  - Gated Now Playing artwork and progress animations on `Lifecycle.State.RESUMED` and non-obscured sheet visibility, and throttled frame loops to ~33 ms (`~30 fps`).
- **Scanner, Room Database, Search & Tag Editing:**
  - Verified MediaStore `albumart` URIs via `BitmapFactory.Options(inJustDecodeBounds = true)` with Coil error placeholder fallback in `YaazhArtwork`, and updated cached embedded artwork atomically.
  - Replaced destructive `OnConflictStrategy.REPLACE` with `OnConflictStrategy.IGNORE` + `@Update` in `SongDao` and updated `scanLibrary(forceRebuild = true)` in-place so playlists, lyrics, favorites, ratings, stats, and history are preserved across rescans; chunked `deleteByIds()` batches at 500 IDs.
  - Replaced N+1 per-playlist DAO queries with reactive `observePlaylistSummaries()` (`LEFT JOIN`), normalized SAF/local folder matching (`ESCAPE '!'`), moved `observePlaybackStats()` and `SearchViewModel` filtering/sorting to `Dispatchers.Default`, seeded built-in EQ presets synchronously in `YaazhDatabase.onCreate()`, and ordered `MIGRATION_2_3` `song_stats` FK creation after `songs_new` rename.
  - Enforced the 150 MB tag-editor size limit for `ContentResolver` reads, restored backup audio bytes on failed `"wt"` stream writes, preserved unedited ID3v2/Vorbis frames & MIME types (including ID3v2.4 footer offsets), and failed explicitly for unsupported audio containers or storage permission denials.
- **UI, Widgets & Release Packaging:**
  - Capped `RemoteViews` shape bitmap pixel budgets (`48,000 px`), recycled shared artwork thumbnails after binder dispatch, and executed widget playback commands on `Dispatchers.Main` awaiting updated playback state.
  - Preserved dialog, sheet, selection, and editor form state across configuration changes using Bundle-safe `rememberSaveable`, guarded startup intents with `savedInstanceState == null`, removed duplicate `MetadataEditorDialog` in `NowPlayingScreen`, wired Library playlist click navigation, used composite Lazy keys (`"${it.id}_${it.name}"`) for albums/artists, and wrapped QR code generation in `runCatching`.
  - Updated `baseline-prof.txt` (`YaazhMediaSessionService`), enabled `resValues = true` in `app/build.gradle.kts` for variant-safe `shortcuts.xml` `targetPackage`, and hardened ProGuard keep rules for LRCLIB Kotlinx serializers.

---

## [1.0.1] - 2026-12-03

Stability, performance, contrast, widget, and release packaging release for **Yaazh**.

### Added
- **Library Lyrics Hint & Filter:** Added a `"Lyrics available"` badge on songs with local/cached lyrics and a Library filter chip (`58a82bc`).
- **Repository Docs & Issue Templates:** Added `.github/ISSUE_TEMPLATE/{bug_report.md,feature_request.md,config.yml}` and embedded app UI screenshots in [README.md](README.md).

### Fixed
- **AMOLED Now Playing Contrast:** Improved Now Playing icon and text contrast in AMOLED Black mode (`4244294`).
- **Listening Time & Room `song_stats` Isolation:** Tracked actual playback listening duration in `PlaybackController` / `PlaybackHistoryDao` (`53148cf`), and moved `play_count` / `last_played_ms` into a separate `song_stats` table with `MIGRATION_2_3` so playback updates never invalidate `songs` Flows across Home, Library, Search, and Playlists.
- **Startup, Hang & Recomposition Fixes:**
  - Replaced full-library observation in `PlayerViewModel` (`observeSongById`) and `HomeViewModel` (`observeSongCount`).
  - Isolated `metadataDraft` inside `MetadataEditorOverlay` so `YaazhAppShell` does not recompose every 450 ms.
  - Offloaded `AudioEffectsController` binder calls (`EqualizerRepositoryImpl`) and initial FFmpeg `.so` loading (`PlaybackController`) off the main thread.
  - Batched `scanLibrary` upserts (`250` items via `@Transaction applyScanBatch`), guarded non-forced empty scans against wiping `songs`, wired `autoScanOnStartup`, applied saved speed/pitch/skip-silence on lazy cold-start player creation, and propagated FFmpeg fatal read errors (`bytesRead < -1`) via `SampleStream.maybeThrowError()`.
- **Widgets:** Rewrote Compact & Large `RemoteViews` widgets with crisp native vector icons and density-scaled corner radii (`YaazhWidgets.kt`, `YaazhWidgetTest.kt`).

### Changed
- **Privacy & About Wording:** Clarified across `AboutScreen`, `SupportDeveloperCard`, `PRIVACY.md`, Fastlane, and `README.md` that local playback and library management are 100% offline with zero ads/telemetry while `INTERNET` is used strictly for optional LRCLIB (`lrclib.net`) lyrics fetching, and updated widget references from Glance to native `RemoteViews`.
- **Build & Release Pipeline:** Pinned `ndkVersion = "27.3.13750724"` in `core/audio/build.gradle.kts`, and updated `.github/workflows/release.yml` to build ABI-split (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) + `universal` signed release APKs alongside a single universal debug APK (`yaazh-<tag>-debug.apk`).

---

## [1.0.0] - 2026-12-02

Initial public open-source release of **Yaazh**, an offline-first Android music player with Material 3 UI, Media3 ExoPlayer, native LGPL-2.1 FFmpeg audio decoding, synced lyrics, DSP equalizer, and direct home-screen widgets.

### Added
- **Multi-Module Architecture & Personalization:**
  - 16-module Clean Architecture + MVVM codebase (`app`, `core:model`, `core:common`, `core:database`, `core:datastore`, `core:audio`, `core:ui`, `domain`, `data`, `feature:home`, `feature:library`, `feature:player`, `feature:search`, `feature:playlist`, `feature:equalizer`, `feature:settings`) wired with Dagger Hilt `2.60.1`, Room `2.8.5` (FTS4), and Jetpack DataStore `1.3.0`.
  - Material 3 adaptive UI with **12 color presets**, **4 theme modes** (`System default`, `Light`, `Dark`, `AMOLED Black`), dynamic Material You palette tinting, custom accent selection, customizable Home sections, and list density options.
  - Home dashboard featuring an inline Search shortcut bar and a **Fetch Lyrics** shortcut button next to Refresh for quick library lyrics syncing.
  - In-app **About & Support Developer** card supporting GitHub Sponsors and build-time configurable UPI QR codes.
- **Dual-Tier Audio Playback & Native FFmpeg Engine:**
  - Tier 1 **Media3 ExoPlayer 1.11.1** (`MP3`, `AAC`, `WAV`, `FLAC`, `OGG Vorbis`, `Opus`, `AMR`) backed by Tier 2 native **LGPL-2.1+ FFmpeg 7.1.1** (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) supporting `ALAC`, `WMA`, `AIFF`, `APE`, `WavPack`, `TTA`, `AC-3`, `E-AC-3`, `DTS`, `DSD` (`DSF`/`DFF`), `MKA`, and `CAF`.
  - Cross-compiled C++/JNI bridge (`scripts/build_ffmpeg_android.sh`) built with `-O3` optimizations and ARM NEON SIMD (`arm64-v8a`, `armeabi-v7a`) plus 16 KB page-size linker alignment (`-Wl,-z,max-page-size=16384`).
  - `YaazhMediaSessionService` foreground playback, lock-screen & notification controls, gapless playback, crossfade, pause/resume fade, ReplayGain, soft-limited volume boost, channel balance, mono mode, playback speed (`0.5x–3.0x`) & pitch, skip silence, sleep timer, shake-to-skip, per-track decoder diagnostics, and 5/10-band equalizer with **15 built-in presets** and custom user presets.
- **Library Discovery, Permissions, Search & Tag Editing:**
  - Incremental local MediaStore + Storage Access Framework (SAF) scanning across **13 library categories**, folder exclusion rules, file rename & delete, duplicate detection, and M3U/M3U8 playlist import/export.
  - Runtime permission prompts covering Audio/Storage (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`), Notifications (`POST_NOTIFICATIONS`), Android 12+ Nearby Devices (`BLUETOOTH_CONNECT` / `BLUETOOTH_SCAN` with `neverForLocation`), and optional All Files Access.
  - Room FTS4 instant search with format filters and synchronous `TextFieldValue` input handling to prevent IME character reordering during fast typing.
  - Background ID3v2 / FLAC / MP4 tag and embedded album art editor running on `Dispatchers.IO`.
- **Synced Lyrics & Cascading LRCLIB Lookup:**
  - Priority lookup order: local Room cache → embedded tags (`SYLT`/`USLT`, Vorbis, `©lyr`) → local `.lrc`/`.txt` sidecar files → opt-in `lrclib.net` lookup.
  - Automatic `LyricsNormalizer` cleanup (`- MassTamilan.com`, bitrate tags, brackets) paired with cascading 3-pass fallback (`Title + Artist` → `Title alone` → `First two words`).
  - Filters site promotional/watermark strings from embedded lyrics.
  - Always-visible **Get Lyrics**, **Add .LRC**, and **Paste Lyric** buttons in Now Playing, interactive `collectIsDraggedAsState()` auto-scroll pause/resume with **Sync paused — tap to center**, fullscreen lyrics viewer, and adjustable font size.
- **Native Home Screen Widgets:**
  - Direct `AppWidgetProvider` + `RemoteViews` **Compact (`YaazhCompactWidgetReceiver`)** and **Large (`YaazhLargeWidgetReceiver`)** widgets with downsampled album art, audio format pill, Play/Pause/Previous/Next controls, **4 widget themes**, customizable corner radius, and a **1%–100% transparency** slider.

### Performance & Reliability
- Eliminated main-thread disk, tag, and database operations; removed per-tick playback state collection from `HomeViewModel` to stop unnecessary Home recompositions.
- Fixed dark-mode light-surface bleed on the persistent mini-player bar by grounding root `YaazhNavHost` surface polarity and night splash theme attributes.
- Added Compose stability configuration (`compose_compiler_config.conf`), debug-only `StrictMode`, hardened `releaseLike` verification variant with R8 + ProGuard keep rules, and `baseline-prof.txt` + `androidx.profileinstaller`.

### Security & Privacy
- Verified zero telemetry/tracking and `ACCESS_NETWORK_STATE` removal (`tools:node="remove"`), keeping FFmpeg built strictly with `--disable-network` while isolating `INTERNET` solely to opt-in `lrclib.net` requests.
- Enforced safe file/URI validation via `PathValidator` during M3U imports, sidecar access, and metadata edits.

### CI/CD & Build
- Automated GitHub Actions CI ([ci.yml](.github/workflows/ci.yml)) running unit tests across all modules, `lintDebug`, and `debug`/`releaseLike` APK builds on NDK `27.3.13750724` + CMake `3.31.5`.
- Automated signed multi-architecture release workflow ([release.yml](.github/workflows/release.yml)) producing verified per-ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) and `universal` release + debug APKs, R8 `mapping.txt`, and `SHA256SUMS.txt`.
