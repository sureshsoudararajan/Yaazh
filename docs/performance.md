# Yaazh UI & Playback Performance Diagnosis

## 1. Architecture Summary (Step 0 Discovery)
- **UI**: Jetpack Compose + Material 3 (`composeBom = 2026.11.01`, `minSdk = 26`, `targetSdk = 36`)
- **DI**: Hilt (`2.60.1`) with KSP (`2.3.14`)
- **Database**: Room (`2.8.5`) with FTS4 search (`songDao`, `playlistDao`, `searchHistoryDao`)
- **Image Loader**: Coil (`2.7.0`)
- **Media Engine**: AndroidX Media3 ExoPlayer + `MediaSessionService` (`1.11.1`)
- **FFmpeg Integration**: Native C++ JNI bridge (`core/audio/src/main/cpp/yaazh_ffmpeg_jni.cpp` + `CMakeLists.txt`) built with NDK/CMake (`3.31.5`), using `FfmpegNativeBridge` (`FfmpegStreamBridge`, `FfmpegOpenResult`, `FfmpegProbeInfo`)
- **Build Types**: `debug`, `release`, and `releaseLike` (added for reproducible non-debuggable profiling)

## 2. Main-Thread & Recomposition Audit (Phase 2)

| Location | Operation | Original Thread / Scope | Impact | Fix Applied |
|---|---|---|---|---|
| `feature/player/.../MetadataEditorDialog.kt` | `contentResolver.openInputStream(uri)?.use { it.readBytes() }` | Main thread inside activity result callback | High (disk I/O on Main -> StrictMode violation & frame drop) | Offloaded image read to `withContext(Dispatchers.IO)` via `rememberCoroutineScope()` |
| `feature/home/.../HomeViewModel.kt` | `combine(..., playbackRepository.playbackState)` | `viewModelScope` (Main) | High (~450ms playback ticks forced `HomeScreen` carousels to recompose while playing, despite `HomeScreen` not reading `playbackState`) | Removed `playbackState` from `HomeViewModel.uiState` and added `.flowOn(dispatchers.default)` |
| `data/.../LibraryRepositoryImpl.kt` | `observeSongs`, `observeFolders` (`groupBy`/`sortedBy`/`map`), `observeAlbums`, etc. | Collector dispatcher (Main unless downstream uses `flowOn`) | Medium (list mapping & folder grouping/sorting on UI thread during scans/updates) | Added `.flowOn(dispatchers.default)` to all repository observation flows |
| `data/.../SearchRepositoryImpl.kt` | FTS4/LIKE results merging (`distinctBy`, `groupBy`) | Collector dispatcher (Main) | Medium (CPU allocation during typing) | Added `.flowOn(dispatchers.default)` |
| `feature/search/.../SearchScreen.kt` | `OutlinedTextField(value = state.query, ...)` round-tripping through `StateFlow` | UI + ViewModel async debounce | High (fast typing caused IME cursor/letter transposition, e.g. `suresh` -> `surshe`) | Switched input field to synchronous local `TextFieldValue` (`rememberSaveable`) |
| `app/.../YaazhApplication.kt` | `appScope.launch { combine(...) }` observing widget state & appearance on startup | Background coroutine scope (`Dispatchers.Default`) | Low–Medium (rapid preference/slider writes triggered redundant widget updates) | Debounced emissions (`60ms`) and serialized direct `AppWidgetManager`/`RemoteViews` updates via `Mutex`; added `StrictMode` inside `if (BuildConfig.DEBUG)` |
| `compose_compiler_config.conf` | `:core:model` & `:domain` data classes containing `List`/`Set` fields | Compose Compiler stability analysis | Medium (skippability skipped for domain collections without stability config) | Added `compose_compiler_config.conf` wired via root `build.gradle.kts` (`org.jetbrains.kotlin.plugin.compose`) |
| `core/audio/src/main/cpp/CMakeLists.txt` & `scripts/build_ffmpeg_android.sh` | C++/FFmpeg build flags (`-O2`, `--enable-small`, `--disable-asm`) | Native audio decoding | Medium–High (software FFmpeg decoders lacked `-O3` & ARM NEON SIMD) | Enabled `-O3` in `CMakeLists.txt` + `core/audio/build.gradle.kts`, and enabled `-O3` + ARM NEON (`--enable-neon`) in `build_ffmpeg_android.sh` |
| `core/database/.../Entities.kt` & `YaazhDatabase.kt` | `play_count` / `last_played_ms` updates on `songs` table | `Dispatchers.IO` | High (every `recordPlayback` invalidated all `songs` Flows across Home, Library, Search, and Playlists) | Moved play stats to `song_stats` (`SongStatsEntity` + `MIGRATION_2_3`) so `songs` Flows stay quiet |
| `feature/player/.../PlayerViewModel.kt` & `feature/home/.../HomeViewModel.kt` | `observeSongs().map { associateBy }` & full list `.size` | Background/Main | High (observed and copied the entire library on every DB update) | Replaced with `observeSongById(songId)` (`flatMapLatest`) in `PlayerViewModel` and `observeSongCount()` in `HomeViewModel` |
| `app/.../navigation/YaazhNavHost.kt` | `playerViewModel.uiState.collectAsStateWithLifecycle()` in `YaazhAppShell` | Main (Compose) | High (recomposed the entire navigation shell every ~450 ms playback tick) | Exposed `metadataDraft` as a dedicated `StateFlow` collected inside a scoped `MetadataEditorOverlay` child composable |
| `data/.../EqualizerRepositoryImpl.kt` & `core/audio/.../PlaybackController.kt` | `AudioEffectsController.*` binder calls & eager `buildDiagnostics(0)` (`FfmpegNativeBridge`) | Main thread | High (`System.loadLibrary` of 5 FFmpeg `.so` libs at launch + synchronous audio effect IPC on UI actions) | Wrapped all `effectsController.*` calls in `withContext(dispatchers.io)` and deferred `buildDiagnostics(0)` to `backgroundScope` (`Dispatchers.IO`) |
| `data/.../LibraryRepositoryImpl.kt` | `scanLibrary` 25-row batches & empty-scan `clearAll()` | `Dispatchers.IO` | Medium–High (frequent DB invalidation storms + accidental library wipe if MediaStore/SAF returns empty) | Increased scan batch size to `250` via `@Transaction applyScanBatch`, replaced `OnConflictStrategy.REPLACE` with `IGNORE` + `@Update`, preserved existing rows on `forceRebuild`, chunked `deleteByIds` (500 IDs), and guarded empty scans against wiping `songs` |
| `core/audio/.../YaazhMediaSessionService.kt` | `onStartCommand()` calling `triggerNotificationUpdate()` | Main service loop | Critical (Media3 posts notification via `startForegroundService()` triggering infinite loop) | Deleted `onStartCommand()` override cleanly |
| `core/audio/.../YaazhFfmpegMediaSource.kt` | Synchronous `FfmpegNativeBridge.readPcm` & `seek` on ExoPlayer thread | ExoPlayer playback thread | High (blocking I/O & seek stalls) | Offloaded decoding/seeking onto `Dispatchers.IO` with a bounded `ArrayDeque<PcmChunk>` (`16 KB × 24`) and `nativeSessionLock` teardown guard |
| `core/audio/.../AudioEffectsController.kt` & `PlaybackController.kt` | Eager hardware `AudioEffect` allocation & full-library `setMediaItems()` | Main / Session Init | High (DSP memory/CPU & large queue OOM/binder pressure) | Switched to `AudioEffect.queryEffects()` + lazy enable/release, windowed ExoPlayer queue (`±50`), and paginated `MediaLibrarySession.onGetChildren()` |
| `feature/player/.../PlayerVisualComponents.kt` & `NowPlayingScreen.kt` | Unbounded `withFrameNanos` / `rememberInfiniteTransition` redraws | Compose UI thread | Medium–High (continuous 60–120 fps GPU/CPU battery drain) | Gated animations on `Lifecycle.State.RESUMED` & `!isSheetCovering`, and throttled updates to ~33 ms (`~30 fps`) |
| `data/.../PlaylistRepositoryImpl.kt` & `feature/search/.../SearchViewModel.kt` | N+1 per-playlist queries & Main-thread search sorting | UI / Collector thread | Medium (scroll/query jank on large libraries) | Replaced N+1 queries with SQL `LEFT JOIN` `observePlaylistSummaries()` and added `.flowOn(Dispatchers.Default)` in `SearchViewModel` |
| `app/.../YaazhWidgets.kt` | Uncapped `ARGB_8888` widget shape bitmaps (`3x–4x`) | `UpdaterScope` / Binder IPC | Medium–High (`TransactionTooLargeException` on high-DPI / large widgets) | Capped bitmap pixels (`MAX_SHAPE_PIXELS = 48_000`), recycled shared thumbnails, and dispatched widget actions on `Dispatchers.Main` |

## 3. Release Verification, R8 ProGuard Rules & Baseline Profiles
- **`releaseLike` build type (`app/build.gradle.kts`)**: `initWith(release)`, `isMinifyEnabled = true`, `isShrinkResources = true`, `isDebuggable = false`, signed with the debug keystore, with `matchingFallbacks += listOf("release")`.
- **Debug-only StrictMode (`YaazhApplication.kt`)**: Guarded with `if (BuildConfig.DEBUG)` using `StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog()` and `VmPolicy.Builder().detectAll().penaltyLog()`. Absent from `releaseLike` and `release`.
- **Narrowed Keep Rules**:
  - `core/audio/consumer-rules.pro`: keeps native JNI signatures (`-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }`) and `@Keep` bridge models (`FfmpegOpenResult`, `FfmpegProbeInfo`, `FfmpegStreamBridge`) while allowing non-JNI wrappers such as `FfmpegPcmDecoder` to be minified (`app/build/outputs/mapping/releaseLike/seeds.txt` vs `mapping.txt`).
  - `app/proguard-rules.pro`: targeted rules for Kotlinx Serialization `$$serializer` classes, Room `@Entity`/`RoomDatabase` types, and optional transitive warnings.
- **ART Baseline Profile (`app/src/main/baseline-prof.txt` + `androidx.profileinstaller:1.4.0`)**: Compiles hot startup paths (`YaazhApplication`, `MainActivity`, `YaazhNavHostKt`), Home/Library/Search routes, `PlaybackController`, `YaazhMediaSessionService`, and `FfmpegNativeBridge` into the packaged APK's ART profile.

## 4. Emulator & Physical Device Profiling (`v1.0.2` Baseline & `v1.0.3` Notes)
For `v1.0.3`, automated headless verification covered all 13 Gradle modules (`130` unique JVM/Robolectric tests, `lintDebug`, `:app:lintFdroidDebug`, `:app:lintFullDebug`, and ABI-split `fdroidRelease`/`fullRelease` builds); no live `adb` hardware device was attached in this Linux container, so physical frame-timing (`gfxinfo`) and Motorola background-retention checks remain for on-device QA. For historical `v1.0.2` baseline, smoke and playback stability were verified in an Android 11 (`x86_64` `aosp_atd`, TCG software emulator) installing `app-debug.apk`, playing a 75 s track for 65 seconds with `NotificationProvider: 0`, `Failed to load bitmap: 0`, and `FATAL EXCEPTION: 0` in `adb logcat`. For hardware frame timing (`gfxinfo`) on a physical Android device after installing `app/build/outputs/apk/fdroid/releaseLike/app-fdroid-releaseLike.apk` (or `full/releaseLike`):

```bash
# 1. Install fdroid releaseLike APK
adb install -r app/build/outputs/apk/fdroid/releaseLike/app-fdroid-releaseLike.apk

# 2. Cold startup timing (repeat 3x)
for i in 1 2 3; do
  adb shell am force-stop com.sureshsoudararajan.yaazh
  sleep 1
  adb shell am start -W -n com.sureshsoudararajan.yaazh/.MainActivity
done

# 3. Scroll & frame jank metrics while scrolling Library/Home for ~15s
adb shell dumpsys gfxinfo com.sureshsoudararajan.yaazh reset
# (scroll through library and start playback, then run:)
adb shell dumpsys gfxinfo com.sureshsoudararajan.yaazh framestats

# 4. Verify ZERO StrictMode main-thread violations in debug APK
adb logcat -d | grep -i StrictMode
```
