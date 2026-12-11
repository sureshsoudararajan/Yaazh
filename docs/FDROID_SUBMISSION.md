# F-Droid Packaging & Submission Guide

This document summarizes **Yaazh**'s F-Droid build configuration, clean-room FFmpeg build instructions, and remaining steps before opening an `fdroiddata` Request for Packaging (RFP) / merge request.

---

## 1. Repository & Build Properties

| Field | Value |
|---|---|
| **Application ID** | `com.sureshsoudararajan.yaazh` |
| **License (SPDX)** | `GPL-3.0-or-later` |
| **F-Droid Product Flavor** | `fdroid` (default flavor; omits `MANAGE_EXTERNAL_STORAGE`) |
| **Native NDK / CMake** | NDK `27.3.13750724`, CMake `3.31.5`, FFmpeg `7.1.1` (LGPL-2.1+) |
| **Gradle Wrapper** | `9.6.0-bin` (`distributionSha256Sum` pinned in `gradle/wrapper/gradle-wrapper.properties`) |
| **Fastlane Metadata** | `fastlane/metadata/android/en-US/` (`title.txt`, `short_description.txt`, `full_description.txt`, `changelogs/`, `images/icon.png`, `images/phoneScreenshots/`) |

---

## 2. Clean-Room Verification Summary

- `app/build.gradle.kts` disables `dependenciesInfo` (`includeInApk = false`, `includeInBundle = false`) and release VCS info (`vcsInfo.include = false`).
- `core/audio/src/main/cpp/CMakeLists.txt` and `scripts/build_ffmpeg_android.sh` pass `-ffile-prefix-map` compiler flags and enforce `YAAZH_REQUIRE_FFMPEG=ON` on release/releaseLike builds so stub native builds fail fast.
- `fdroid` flavor builds use scoped `READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE` (maxSdk 32) and Storage Access Framework (`OPEN_DOCUMENT_TREE`) without `MANAGE_EXTERNAL_STORAGE`.
- Online LRCLIB lyrics lookup defaults to **OFF** (`fetchLyricsOnline = false`), prompts before connecting when disabled, and supports user-configured custom LRCLIB base URLs.

---

## 3. Draft `fdroiddata` Recipe (`metadata/com.sureshsoudararajan.yaazh.yml`)

Update `<versionName>`, `<versionCode>`, and `commit:` to match the tagged release once merged to `main`:

```yaml
Categories:
  - Multimedia
License: GPL-3.0-or-later
AuthorName: Suresh Soudararajan
SourceCode: https://github.com/sureshsoudararajan/Yaazh
IssueTracker: https://github.com/sureshsoudararajan/Yaazh/issues
Changelog: https://github.com/sureshsoudararajan/Yaazh/blob/main/CHANGELOG.md

AutoName: Yaazh
Description: |-
  Yaazh is an open-source, offline-first Android music player built with Kotlin,
  Jetpack Compose (Material 3), Media3 ExoPlayer, and native LGPL FFmpeg decoding.

RepoType: git
Repo: https://github.com/sureshsoudararajan/Yaazh.git

Builds:
  - versionName: <versionName>
    versionCode: <versionCode>
    commit: v<versionName>
    subdir: app
    gradle:
      - fdroid
    gradleprops:
      - yaazhRequireFfmpeg=true
    ndk: 27.3.13750724
    srclibs:
      - FFmpeg@n7.1.1
    prebuild:
      - rm -rf ../core/audio/src/main/jniLibs ../core/audio/src/main/ffmpeg ../third_party
      - FFMPEG_SRC_DIR=$$FFmpeg$$ bash ../scripts/build_ffmpeg_android.sh 7.1.1

AutoUpdateMode: Version v%v
UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$
CurrentVersion: <versionName>
CurrentVersionCode: <versionCode>
```

---

## 4. Pre-Submission Checklist

1. **Public repo age:** Initial public commit (`15d3ae0`) was authored `2026-12-02`; F-Droid's Inclusion Policy typically expects ~3 months of public development history (eligible ~`2027-03-02`).
2. **Release prep on `main`:**
   - Merge `fdroid-prep` into `main`.
   - Bump `versionCode` and `versionName` in `app/build.gradle.kts` (e.g., `4` / `1.0.3`), add `fastlane/metadata/android/en-US/changelogs/4.txt` (≤ 500 characters), update `CHANGELOG.md`, and push tag `v1.0.3`.
3. **Clean `fdroidserver` check:** Run `fdroid lint`, `fdroid checkupdates`, and `fdroid build -v -l com.sureshsoudararajan.yaazh` locally before opening the `fdroiddata` merge request.
