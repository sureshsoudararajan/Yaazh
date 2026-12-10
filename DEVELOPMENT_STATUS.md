# Yaazh Development Status (`v1.0.2`)

Current implementation, verification, and release readiness tracking for **Yaazh**.

## Release Checklist

| Area | Status | Notes & References |
| :--- | :---: | :--- |
| **Multi-Module Architecture** | Ready | 16 Gradle modules ([settings.gradle.kts](settings.gradle.kts), [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)) |
| **Dual-Tier Audio Engine (Media3 + FFmpeg 7.1.1)** | Ready | Tier 1 Media3 `1.11.1` + Tier 2 LGPL-2.1 FFmpeg ([scripts/build_ffmpeg_android.sh](scripts/build_ffmpeg_android.sh), [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)) |
| **Synced & Cascading LRCLIB Lyrics** | Ready | Room cache + embedded tags + `.lrc`/`.txt` + 3-pass fallback ([docs/lyrics.md](docs/lyrics.md)) |
| **Native RemoteViews Widgets & Transparency** | Ready | `YaazhCompactWidgetReceiver` & `YaazhLargeWidgetReceiver` with sharp vector icons, density-scaled radii, and `1%–100%` opacity ([AndroidManifest.xml](app/src/main/AndroidManifest.xml)) |
| **Permissions & Privacy Isolation** | Ready | Runtime Audio, Notifications, Nearby Devices (`BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN`), zero telemetry, optional LRCLIB `INTERNET` ([PRIVACY.md](PRIVACY.md)) |
| **Performance, R8 & Baseline Profile** | Ready | Isolated `song_stats` (`MIGRATION_2_3`), deferred FFmpeg `.so` loading, `StrictMode`, `releaseLike` verified, `baseline-prof.txt` ([docs/performance.md](docs/performance.md)) |
| **ABI Splits & Release Signing Config** | Ready | `-PenableAbiSplits=true` per-ABI + universal builds ([app/build.gradle.kts](app/build.gradle.kts)) |
| **GitHub Actions CI & Signed Releases** | Ready | `setup-android@v4`, NDK `27.3.13750724`, CMake `3.31.5`, `apksigner`, `SHA256SUMS.txt` ([ci.yml](.github/workflows/ci.yml), [release.yml](.github/workflows/release.yml)) |

---

## Automated Test Suites

| Module | Test Suite File | Coverage Focus |
| :--- | :--- | :--- |
| `:app` | [YaazhWidgetTest.kt](app/src/test/kotlin/com/sureshsoudararajan/yaazh/widget/YaazhWidgetTest.kt) | Robolectric API 29 & 35 Compact/Large RemoteViews rendering, idle & playing states |
| `:core:audio` | [AudioDecoderErrorTranslatorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/AudioDecoderErrorTranslatorTest.kt) | User-friendly decoder & container error mapping |
| `:core:audio` | [AudioFormatDetectorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/AudioFormatDetectorTest.kt) | Tier 1 Media3 vs Tier 2 FFmpeg codec/extension classification |
| `:core:audio` | [YaazhAudioProcessorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/dsp/YaazhAudioProcessorTest.kt) | DSP stereo balance, mono downmix, gain/ReplayGain clamping |
| `:core:common` | [FormattersAndValidatorTest.kt](core/common/src/test/kotlin/com/sureshsoudararajan/yaazh/core/common/FormattersAndValidatorTest.kt) | Duration/bitrate formatters and path traversal safety |
| `:core:database` | [YaazhDatabaseTest.kt](core/database/src/test/kotlin/com/sureshsoudararajan/yaazh/core/database/YaazhDatabaseTest.kt) | Room schema v3, `MIGRATION_2_3` (`song_stats`), FTS4 full-text search, lyrics cache, playback listening time |
| `:core:model` | [AudioFormatTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/AudioFormatTest.kt) | Supported audio formats & decoder tier metadata |
| `:core:model` | [DefaultEqualizerPresetsTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/DefaultEqualizerPresetsTest.kt) | Integrity of 14 built-in equalizer presets & band curves |
| `:core:model` | [ThemeModelsTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/ThemeModelsTest.kt) | Theme presets, player/progress styles, `1%–100%` widget transparency bounds |
| `:core:ui` | [QrCodeGeneratorTest.kt](core/ui/src/test/kotlin/com/sureshsoudararajan/yaazh/core/ui/components/QrCodeGeneratorTest.kt) | UPI payment URI encoding & QR matrix generation |
| `:data` | [LyricsSystemTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/lyrics/LyricsSystemTest.kt) | Promo watermark filtering, tag cleaning, cascading 3-pass LRCLIB search |
| `:data` | [DataParsersAndWritersTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/repository/DataParsersAndWritersTest.kt) | LRC timestamp parser, ID3v2/M3U parsing and serialization |

---

## Release Build Matrix (`v*` Tag)

When pushing a `v*` tag (such as `v1.0.2`), [release.yml](.github/workflows/release.yml) builds and attaches all 8 release assets after `apksigner` signature verification:

- **Signed Release APKs:** `yaazh-<tag>-arm64-v8a.apk`, `yaazh-<tag>-armeabi-v7a.apk`, `yaazh-<tag>-x86_64.apk`, `yaazh-<tag>-x86.apk`, `yaazh-<tag>-universal.apk`
- **Debug APK:** `yaazh-<tag>-debug.apk` (single universal APK containing all 4 ABIs)
- **Symbol Mapping & Checksums:** `yaazh-<tag>-mapping.txt`, `SHA256SUMS.txt`

---

## `v1.0.2` Fixes & Enhancements

- **MediaSession & Audio Stability:** Deleted redundant `onStartCommand()` loop in `YaazhMediaSessionService` (verified zero `NotificationProvider` log warnings across 65 s live playback on Android 11 emulator), windowed `PlaybackController` queues, offloaded FFmpeg reads/seeks off the playback thread with synchronized session teardown, propagated `EIO` errors and 4-byte UTF-8 JNI metadata, and lazily instantiated hardware `AudioEffect`s with DataStore persistence.
- **Database, Scanner & Tag Editor Safety:** Made library rebuilds and `SongDao` upserts non-destructive (preserving FKs, playlists, ratings, favorites, stats, and lyrics), chunked SQLite deletes, replaced N+1 playlist queries with SQL `LEFT JOIN` summaries, enforced 150 MB size checks + write-failure backup rollback in `MetadataRepositoryImpl`, preserved unedited ID3v2/Vorbis tags, and guarded external URI synthetic track IDs against foreign-key crashes.
- **Settings Wiring, Widgets, UI & Release Hardening:** Wired gapless playback, pause fade-in/out, headset plug/unplug behavior, startup position restore, lifecycle-gated shake-to-skip, and blurred artwork backdrops; gated/throttled Now Playing animations; capped `RemoteViews` bitmap memory; converted UI dialogs/forms to Bundle-safe `rememberSaveable`; fixed `baseline-prof.txt`, `resValues`/`shortcuts.xml`, and LRCLIB R8 keep rules.

---

## `v1.0.1` Fixes & Enhancements

- **AMOLED Contrast & Library Lyrics Hint:** High-contrast icons/typography on AMOLED Now Playing (`4244294`) and "Lyrics available" badge + filter chip in Library (`58a82bc`).
- **Listening Time & Widget Polish:** Accurate playback listening duration tracking (`53148cf`) and native vector icons + density-scaled corner radii in Compact & Large `RemoteViews` widgets.
- **Hang & Startup Reliability:** Moved `play_count` / `last_played_ms` to `song_stats` (`MIGRATION_2_3`), replaced full-library flows in `PlayerViewModel` and `HomeViewModel`, isolated `metadataDraft` in `YaazhAppShell`, offloaded `AudioEffectsController` and startup FFmpeg `.so` diagnostics to `Dispatchers.IO`, batched scans (`250` items) with empty-scan wipe guard, wired `autoScanOnStartup`, applied saved speed/pitch/skip-silence on lazy player creation, and propagated FFmpeg read errors via `SampleStream.maybeThrowError()`.
- **Docs & Issue Templates:** Clarified optional `INTERNET` usage for LRCLIB across About, Privacy Policy, Fastlane, and README; added `.github/ISSUE_TEMPLATE/{bug_report.md,feature_request.md,config.yml}` and embedded screenshots in `README.md`.
