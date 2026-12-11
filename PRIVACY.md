# Privacy Policy for Yaazh

**Effective Date:** December 2026

Yaazh is an open-source, offline-first local music player. Your privacy is fundamental to its design.

## 1. Zero Data Collection or Tracking
- **No accounts or registration** are required or supported.
- **No analytics, telemetry, crash reporting SDKs, or tracking** are included.
- **No advertisements** are displayed.
- **No audio files, listening history, playlists, or personal identifiers** ever leave your device.

## 2. Optional Online Lyrics Lookup (`INTERNET`)
- Local music playback and library management are **100% offline** with zero ads, analytics, or telemetry.
- `android.permission.INTERNET` is used **strictly** for optional online lyrics retrieval from LRCLIB ([lrclib.net](https://lrclib.net)) when **Fetch Lyrics Online (LRCLIB)** is enabled in Settings or when you explicitly tap **Get Lyrics** / **Fetch Lyrics** / manual lyrics search.
- When queried (only if no embedded lyrics or local `.lrc`/`.txt` sidecar file exists), Yaazh sends only cleaned track metadata (`track_name`, optional `artist_name`/`album_name`, and track `duration`) with a descriptive open-source `User-Agent`.
- You can disable online lyrics fetching at any time under **Settings → Lyrics & LRCLIB**.

## 3. Permissions Used
- `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (Android 8–12): Used solely to scan and play local audio files on your device.
- Storage Access Framework (SAF) folder permissions (and optional `MANAGE_EXTERNAL_STORAGE` / All Files Access in the GitHub `full` flavor only; omitted in the `fdroid` flavor): Used only for folders you select or to rename, delete, and edit metadata/lyrics on local audio files when you request those actions.
- `POST_NOTIFICATIONS` (Android 13+): Used solely to display media playback controls and artwork in the notification shade and lock screen.
- `BLUETOOTH_CONNECT` & `BLUETOOTH_SCAN` (`neverForLocation`, Android 12+ Nearby Devices): Used solely to detect and route playback controls with paired Bluetooth headphones and speakers.
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: Used solely to keep audio playing reliably in the background and when the screen is locked.
- `WAKE_LOCK`: Used by Media3 ExoPlayer during active audio playback to prevent CPU sleep interruptions.

## 4. Local Storage
All library metadata, cached lyrics, playlists, equalizer presets, playback statistics, and preferences are stored locally in the app's private Room database and DataStore on your device and can be cleared or reset at any time.
