# Security Policy

Yaazh is an open-source, offline-first local music player. Because users open untrusted local audio files, playlists, and `.lrc` sidecars from external storage, input validation and permission minimization are core engineering priorities.

---

## Security & Privacy Design Overview

1. **Minimal Network Footprint & Strict FFmpeg Isolation:**
   - Native FFmpeg libraries (`libavformat`, `libavcodec`, `libswresample`, `libavutil`) are compiled with `--disable-network`, `--disable-encoders`, `--disable-muxers`, and `--enable-protocol=file`, eliminating remote protocol attack surface inside native C code ([docs/FFMPEG_LICENSING.md](docs/FFMPEG_LICENSING.md)).
   - `android.permission.ACCESS_NETWORK_STATE` is explicitly removed (`tools:node="remove"` in [AndroidManifest.xml](app/src/main/AndroidManifest.xml)).
   - `android.permission.INTERNET` is used solely for optional opt-in lyrics lookup against `https://lrclib.net` inside `:data`, transmitting only cleaned track metadata when initiated or enabled by the user ([PRIVACY.md](PRIVACY.md)).

2. **Native Code & Container Parsing Hardening:**
   - Only explicitly vetted audio demuxers, parsers, and decoders are compiled into FFmpeg (`scripts/build_ffmpeg_android.sh`); all video codecs and unnecessary container formats are stripped.
   - Native FFmpeg JNI libraries compile with `-O3`, propagate read errors as `AVERROR(EIO)` rather than truncated streams, decode UTF-8 metadata safely into UTF-16 JNI strings, synchronize session teardown, and use 16 KB ELF page alignment (`-Wl,-z,max-page-size=16384`).
   - File metadata editing in `MetadataRepositoryImpl` enforces a 150 MB read cap across both local files and `ContentResolver` URIs, restores backup bytes if `"wt"` stream writing fails, and explicitly rejects unsupported containers.

3. **Path & URI Validation:**
   - [PathValidator.kt](core/common/src/main/kotlin/com/sureshsoudararajan/yaazh/core/common/PathValidator.kt) guards file operations, M3U/M3U8 playlist imports, sidecar lyric resolution, and metadata writes against path traversal and malformed URI schemes.
   - `MainActivity` accepts `ACTION_VIEW` intents strictly for `file` / `content` schemes with `audio/*` MIME types.

4. **Scoped Runtime Permissions:**
   - Audio access (`READ_MEDIA_AUDIO` / `READ_EXTERNAL_STORAGE`), Media Notifications (`POST_NOTIFICATIONS`), Nearby Bluetooth Devices (`BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN` with `usesPermissionFlags="neverForLocation"`), and optional All Files Access (`MANAGE_EXTERNAL_STORAGE` in the GitHub `full` flavor only; omitted in `fdroid`) are requested strictly for their documented user-facing purpose.

5. **Signed Release Verification:**
   - Every official GitHub release binary is verified via `apksigner verify --print-certs` and published with a sorted `SHA256SUMS.txt` digest manifest ([.github/workflows/release.yml](.github/workflows/release.yml)).

---

## Supported Versions

| Version | Supported | Notes |
| :---: | :---: | :--- |
| `1.0.x` | Yes | Current release (`v1.0.3`) on `main` with active maintenance |

---

## Reporting a Vulnerability

If you discover a security issue (such as a native FFmpeg/JNI memory safety bug, path traversal in playlist/sidecar parsing, or unsafe `Intent`/`URI` handling):

1. **Please do NOT open a public GitHub issue** with exploit payloads or trigger files.
2. Report privately via [GitHub Security Advisories](https://github.com/sureshsoudararajan/Yaazh/security/advisories/new).
3. Include the affected module or version, clear reproduction steps, and (where possible) a minimal malformed sample or stack trace.

We aim to acknowledge reports within 72 hours, validate fixes with automated unit tests, and publish an advisory once a fix is released.
