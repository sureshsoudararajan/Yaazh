package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LyricWordSpan(
    val timestampMs: Long,
    val text: String,
)

@Serializable
data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val words: List<LyricWordSpan> = emptyList(),
)

@Serializable
enum class LyricsSourceType {
    EMBEDDED,
    LOCAL_LRC,
    LRCLIB,
    MANUAL,
    NONE,
}

@Serializable
data class LyricsMetadata(
    val artist: String? = null,
    val title: String? = null,
    val album: String? = null,
    val author: String? = null,
    val length: String? = null,
    val offsetMs: Long = 0L,
)

@Serializable
data class LyricsData(
    val songId: Long,
    val isSynchronized: Boolean,
    val lines: List<LyricLine>,
    val rawText: String,
    val sourceLabel: String = "",
    val sourceType: LyricsSourceType = LyricsSourceType.NONE,
    val isInstrumental: Boolean = false,
    val isFromCache: Boolean = false,
    val isNotFound: Boolean = false,
    val isOfflineBlocked: Boolean = false,
    val metadata: LyricsMetadata = LyricsMetadata(),
    val skippedBadLines: Int = 0,
)

@Serializable
data class LyricsSearchCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Double,
    val isSynced: Boolean,
    val isInstrumental: Boolean,
    val plainLyrics: String?,
    val syncedLyrics: String?,
    val matchScore: Double = 0.0,
)

@Serializable
data class LyricsBatchProgress(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val found: Int = 0,
    val failed: Int = 0,
    val currentTitle: String = "",
)

@Serializable
enum class SortOrder(val displayName: String) {
    TITLE_ASC("Title (A-Z)"),
    TITLE_DESC("Title (Z-A)"),
    ARTIST_ASC("Artist (A-Z)"),
    ALBUM_ASC("Album (A-Z)"),
    DURATION_DESC("Duration (Longest)"),
    DATE_ADDED_DESC("Recently Added"),
    PLAY_COUNT_DESC("Most Played"),
    YEAR_DESC("Year (Newest)"),
    SIZE_DESC("File Size (Largest)"),
}

@Serializable
data class ScanProgress(
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFile: String = "",
    val duplicatesFound: Int = 0,
    val missingRemoved: Int = 0,
    val errorMessage: String? = null,
)

@Serializable
data class PlaybackPreferences(
    val audioEngine: AudioEnginePreference = AudioEnginePreference.AUTO,
    val gaplessPlayback: Boolean = true,
    val crossfadeDurationSec: Int = 0,
    val fadeInOutOnPause: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val skipSilence: Boolean = false,
    val rememberLastPosition: Boolean = true,
    val resumeOnStartup: Boolean = false,
    val audioFocusBehavior: AudioFocusBehavior = AudioFocusBehavior.DUCK_AND_PAUSE,
    val headsetBehavior: HeadsetBehavior = HeadsetBehavior.PAUSE_ON_UNPLUG,
    val shakeToSkipEnabled: Boolean = false,
    val lyricFontSizeSp: Int = 18,
    val fetchLyricsOnline: Boolean = false,
    val lrclibBaseUrl: String = DEFAULT_LRCLIB_BASE_URL,
    val preferSyncedLyrics: Boolean = true,
    val autoScanOnStartup: Boolean = true,
    val largeFileThresholdMb: Int = 25,
)

const val DEFAULT_LRCLIB_BASE_URL = "https://lrclib.net"

/**
 * Validates and normalizes an HTTP(S) base URL for an LRCLIB-compatible server,
 * returning null when blank or malformed.
 */
fun parseNormalizedHttpBaseUrlOrNull(raw: String?): String? {
    val trimmed = raw?.trim()?.trimEnd('/').orEmpty()
    if (trimmed.isEmpty()) return null
    val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "https" && scheme != "http") return null
    if (uri.rawUserInfo != null) return null
    val host = uri.host?.trim().orEmpty()
    if (host.isEmpty() || host.any { it.isWhitespace() }) return null
    val portSuffix = if (uri.port != -1) ":${uri.port}" else ""
    val path = uri.rawPath?.trimEnd('/').orEmpty()
    return "$scheme://$host$portSuffix$path"
}

fun normalizeLrclibBaseUrl(raw: String?): String =
    parseNormalizedHttpBaseUrlOrNull(raw) ?: DEFAULT_LRCLIB_BASE_URL

@Serializable
data class PlaybackStats(
    val totalSongsPlayed: Int = 0,
    val totalListeningTimeMs: Long = 0L,
    val totalSongsInLibrary: Int = 0,
    val totalStorageBytes: Long = 0L,
    val topArtists: List<Artist> = emptyList(),
    val topAlbums: List<Album> = emptyList(),
    val topSongs: List<Song> = emptyList(),
)

data class MetadataEditRequest(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val year: Int,
    val trackNumber: Int,
    val discNumber: Int,
    val composer: String,
    val lyrics: String? = null,
    val newArtworkBytes: ByteArray? = null,
    val removeArtwork: Boolean = false,
)
