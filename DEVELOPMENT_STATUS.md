# Yaazh Development Status (`v1.0.3`, `versionCode 4`)

Current implementation, verification, and release readiness tracking for **Yaazh**.

## Release Checklist

| Area | Status | Notes & References |
| :--- | :---: | :--- |
| **Multi-Module Architecture & Flavors** | Ready | 16 Gradle modules; `fdroid` (default, no `MANAGE_EXTERNAL_STORAGE`) & `full` flavors ([settings.gradle.kts](settings.gradle.kts), [app/build.gradle.kts](app/build.gradle.kts), [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)) |
| **Dual-Tier Audio Engine (Media3 + FFmpeg 7.1.1)** | Ready | Tier 1 Media3 `1.11.1` + Tier 2 LGPL-2.1 FFmpeg built with `-ffile-prefix-map` & SHA-256 verification ([scripts/build_ffmpeg_android.sh](scripts/build_ffmpeg_android.sh), [docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)) |
| **Synced Lyrics & Opt-In LRCLIB** | Ready | Default-OFF online lookup with opt-in prompt, custom LRCLIB URL, 35 ms smooth lyrics scroll, MP4 `mdat`-past parser & SAF sidecars ([docs/lyrics.md](docs/lyrics.md)) |
| **Native RemoteViews Widgets & Transparency** | Ready | `YaazhCompactWidgetReceiver` & `YaazhLargeWidgetReceiver` with Accent Tint default, widget cold-start resume, sharp vector icons & `1%–100%` opacity ([AndroidManifest.xml](app/src/main/AndroidManifest.xml)) |
| **Permissions, Backup & Privacy Isolation** | Ready | Scoped storage + Nearby Devices, default-excluded device-local DB/URIs from cloud backup, disabled `dependenciesInfo` & `vcsInfo` ([PRIVACY.md](PRIVACY.md), [docs/FDROID_SUBMISSION.md](docs/FDROID_SUBMISSION.md)) |
| **Performance, Room v4 & Baseline Profile** | Ready | Room v4 (`MIGRATION_3_4` FTS4 triggers), isolated `song_stats`, non-destructive rescans, `StrictMode`, R8, `baseline-prof.txt` ([docs/performance.md](docs/performance.md)) |
| **ABI Splits & Release Signing Config** | Ready | `-PenableAbiSplits=true` per-ABI + universal builds across `fdroid` and `full` ([app/build.gradle.kts](app/build.gradle.kts)) |
| **GitHub Actions CI & Signed Releases** | Ready | Full-module tests (`test` including `:domain` & `:app` flavors), `lintDebug`, `:app:lintFdroidDebug`, `:app:lintFullDebug`, `apksigner`, `SHA256SUMS.txt` ([ci.yml](.github/workflows/ci.yml), [release.yml](.github/workflows/release.yml)) |

---

## Automated Test Suites

40 unit/Robolectric test files (`130` unique test cases; `142` total executions including `fdroid` + `full` `:app` flavor runs) across all 13 test-bearing Gradle modules:

| Module | Test Suite Files | Coverage Focus |
| :--- | :--- | :--- |
| `:app` | [YaazhWidgetTest.kt](app/src/test/kotlin/com/sureshsoudararajan/yaazh/widget/YaazhWidgetTest.kt) | Robolectric Compact/Large `RemoteViews` rendering, cold-start intents, boundary skip enablement |
| `:core:audio` | [AudioDecoderErrorTranslatorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/AudioDecoderErrorTranslatorTest.kt), [AudioFormatDetectorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/AudioFormatDetectorTest.kt), [YaazhAudioProcessorTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/dsp/YaazhAudioProcessorTest.kt), [AccuratePositionFlowTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/AccuratePositionFlowTest.kt), [CrossfadePolicyTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/CrossfadePolicyTest.kt), [ExternalUriResolutionTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/ExternalUriResolutionTest.kt), [FfmpegStreamBridgeTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/FfmpegStreamBridgeTest.kt), [LargeQueueShuffleGuardTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/LargeQueueShuffleGuardTest.kt), [QueueEmptyResetTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/QueueEmptyResetTest.kt), [ServiceReleaseAndRehydrationTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/ServiceReleaseAndRehydrationTest.kt), [ServiceTaskRemovalPolicyTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/ServiceTaskRemovalPolicyTest.kt), [SkipBoundsAndCommandsTest.kt](core/audio/src/test/kotlin/com/sureshsoudararajan/yaazh/core/audio/SkipBoundsAndCommandsTest.kt) | Format detection (incl. pre-ID3v2), DSP, FFmpeg seek masking, 35 ms lyrics flow, task removal, Repeat One crossfade, queue rehydration, external URI probing, boundary skip commands |
| `:core:common` | [FormattersAndValidatorTest.kt](core/common/src/test/kotlin/com/sureshsoudararajan/yaazh/core/common/FormattersAndValidatorTest.kt) | Duration/bitrate formatters and path traversal safety |
| `:core:database` | [YaazhDatabaseTest.kt](core/database/src/test/kotlin/com/sureshsoudararajan/yaazh/core/database/YaazhDatabaseTest.kt), [EqualizerPresetDaoTest.kt](core/database/src/test/kotlin/com/sureshsoudararajan/yaazh/core/database/EqualizerPresetDaoTest.kt), [SongDaoBatchAndDownloadsTest.kt](core/database/src/test/kotlin/com/sureshsoudararajan/yaazh/core/database/SongDaoBatchAndDownloadsTest.kt), [SongDaoStatsJoinTest.kt](core/database/src/test/kotlin/com/sureshsoudararajan/yaazh/core/database/SongDaoStatsJoinTest.kt) | Room schema v4, `MIGRATION_2_3`/`3_4`, FTS4 triggers, built-in EQ preset write protection, batched deletes, SAF Downloads matching & `song_stats` joins |
| `:core:datastore` | [LastPlaybackSessionTest.kt](core/datastore/src/test/kotlin/com/sureshsoudararajan/yaazh/core/datastore/LastPlaybackSessionTest.kt), [ResetPreferencesTest.kt](core/datastore/src/test/kotlin/com/sureshsoudararajan/yaazh/core/datastore/ResetPreferencesTest.kt), [WidgetThemeStyleDefaultTest.kt](core/datastore/src/test/kotlin/com/sureshsoudararajan/yaazh/core/datastore/WidgetThemeStyleDefaultTest.kt) | Session persistence, full preference reset, Accent Tint widget default |
| `:core:model` | [AudioFormatTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/AudioFormatTest.kt), [DefaultEqualizerPresetsTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/DefaultEqualizerPresetsTest.kt), [ThemeModelsTest.kt](core/model/src/test/kotlin/com/sureshsoudararajan/yaazh/core/model/ThemeModelsTest.kt) | Supported audio formats, 14 built-in EQ presets, theme models & transparency bounds |
| `:core:ui` | [QrCodeGeneratorTest.kt](core/ui/src/test/kotlin/com/sureshsoudararajan/yaazh/core/ui/components/QrCodeGeneratorTest.kt), [ThemeDynamicColorTest.kt](core/ui/src/test/kotlin/com/sureshsoudararajan/yaazh/core/ui/theme/ThemeDynamicColorTest.kt) | UPI QR matrix encoding and custom background luminance contrast tokens |
| `:domain` | [DomainContractsTest.kt](domain/src/test/kotlin/com/sureshsoudararajan/yaazh/domain/repository/DomainContractsTest.kt) | Domain use case / repository contracts |
| `:data` | [LyricsSystemTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/lyrics/LyricsSystemTest.kt), [DataParsersAndWritersTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/repository/DataParsersAndWritersTest.kt), [LibraryHistorySerializationTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/repository/LibraryHistorySerializationTest.kt), [LibraryScanConcurrencyTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/repository/LibraryScanConcurrencyTest.kt), [RestoreQueueTest.kt](data/src/test/kotlin/com/sureshsoudararajan/yaazh/data/repository/RestoreQueueTest.kt) | Promo watermark filtering, 3-pass LRCLIB match scoring, ID3v2/FLAC/MP4 tag & lyrics reading/writing, single-flight scans, FIFO history serialization, queue restore |
| `:feature:*` | [EqualizerViewModelTest.kt](feature/equalizer/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/equalizer/EqualizerViewModelTest.kt), [HomeViewModelTest.kt](feature/home/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/home/HomeViewModelTest.kt), [LibraryViewModelTest.kt](feature/library/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/library/LibraryViewModelTest.kt), [MetadataArtworkScalingTest.kt](feature/player/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/player/MetadataArtworkScalingTest.kt), [PlaylistViewModelTest.kt](feature/playlist/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/playlist/PlaylistViewModelTest.kt), [SearchViewModelTest.kt](feature/search/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/search/SearchViewModelTest.kt), [DynamicColorPolicyTest.kt](feature/settings/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/settings/DynamicColorPolicyTest.kt), [SettingsSectionDefaultsTest.kt](feature/settings/src/test/kotlin/com/sureshsoudararajan/yaazh/feature/settings/SettingsSectionDefaultsTest.kt) | Feature ViewModels, cover art downscaling, dynamic color policy, and collapsible settings defaults |

---

## Release Build Matrix (`v*` Tag)

When pushing a `v*` tag (such as `v1.0.3`), [release.yml](.github/workflows/release.yml) builds and attaches all 14 release assets after `apksigner` signature verification:

- **F-Droid Flavor Signed Release APKs (`fdroid`):** `yaazh-<tag>-fdroid-arm64-v8a.apk`, `yaazh-<tag>-fdroid-armeabi-v7a.apk`, `yaazh-<tag>-fdroid-x86_64.apk`, `yaazh-<tag>-fdroid-x86.apk`, `yaazh-<tag>-fdroid-universal.apk`
- **Full Flavor Signed Release APKs (`full`):** `yaazh-<tag>-full-arm64-v8a.apk`, `yaazh-<tag>-full-armeabi-v7a.apk`, `yaazh-<tag>-full-x86_64.apk`, `yaazh-<tag>-full-x86.apk`, `yaazh-<tag>-full-universal.apk`
- **Debug APK:** `yaazh-<tag>-debug.apk` (single universal `full` debug APK containing all 4 ABIs)
- **Symbol Mappings & Checksums:** `yaazh-<tag>-fdroid-mapping.txt`, `yaazh-<tag>-full-mapping.txt`, `SHA256SUMS.txt`

---

## `v1.0.3` Fixes & Enhancements

- **Phase 1 UX & Playback Fixes:** Synced Material You Dynamic Color toggle with preset selection and disabled below Android 12; added 35 ms lyrics-only position stream with smooth auto-scroll; added collapsible settings sections & unified `YaazhSettingsOptionGroup` cards; resumed widget cold start within Android 12+ foreground-service limits; kept playback alive on swipe from Recents; defaulted widget theme style to **Accent Tint**; disabled/greyed out boundary Previous/Next across player, mini player, notification, and widgets.
- **F-Droid Compliance & Fastlane:** Split `fdroid`/`full` flavors, disabled APK `dependenciesInfo` & release `vcsInfo`, remapped C/C++ build paths (`-ffile-prefix-map`) + FFmpeg SHA-256 verification, defaulted online LRCLIB lookup to **OFF** with opt-in confirmation & custom server URL support, pinned Gradle wrapper SHA-256, and added Fastlane app icon, screenshots, and monochrome adaptive icon layers.
- **Audit Hardening & CI Coverage:** Added Room v4 `MIGRATION_3_4` FTS4 triggers, built-in EQ preset write protection, streaming ID3v2/FLAC tag-write safeguards, trailing MP4 embedded lyrics parsing, SAF sidecar & collision-free IDs, JNI/OOM guards, TalkBack accessibility & custom background contrast fixes, and updated CI/Release workflows to run full-module tests (including `:domain` and `:app` flavors) plus per-flavor lint.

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
