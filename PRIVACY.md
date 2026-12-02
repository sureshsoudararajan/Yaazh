# Privacy Policy for Yaazh

**Effective Date:** December 2026

Yaazh is a 100% offline, open-source local music player. Your privacy is fundamental to its design.

## 1. Zero Data Collection
- **No accounts or registration** are required or supported.
- **No analytics, telemetry, crash reporting SDKs, or tracking** are included.
- **No advertisements** are displayed.
- **No internet permission (`android.permission.INTERNET`)** is requested by the application.
- **No audio files, metadata, playlists, or listening history** ever leave your device.

## 2. Permissions Used
- `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (Android 8–12): Used solely to scan and play local audio files on your device.
- Storage Access Framework (SAF) folder permissions: Used only for folders you explicitly select.
- `POST_NOTIFICATIONS` (Android 13+): Used solely to show the active media playback notification.
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: Used solely to keep audio playing smoothly in the background and when the screen is locked.
- `WAKE_LOCK`: Used by Media3 ExoPlayer during active audio playback to prevent CPU sleep interruptions.

## 3. Local Storage
All library metadata, playlists, equalizer presets, playback statistics, and preferences are stored locally in the app's private database and DataStore on your device and can be cleared or reset at any time.
