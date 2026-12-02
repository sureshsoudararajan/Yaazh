package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = "",
    val albumId: Long = 0L,
    val artistId: Long = 0L,
    val genre: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val composer: String = "",
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val filePath: String = "",
    val contentUri: String = "",
    val artworkUri: String? = null,
    val mimeType: String = "",
    val audioFormat: AudioFormat = AudioFormat.UNKNOWN,
    val codec: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int? = null,
    val channelCount: Int = 2,
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val dateAddedSec: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L,
    val isFavorite: Boolean = false,
    val rating: Int = 0,
    val fileHash: String = "",
) {
    val fileName: String
        get() = filePath.substringAfterLast('/').ifBlank {
            contentUri.substringAfterLast('/').substringAfterLast(':').ifBlank { title }
        }
}

@Serializable
data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val artistId: Long = 0L,
    val year: Int = 0,
    val songCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val artworkUri: String? = null,
)

@Serializable
data class Artist(
    val id: Long,
    val name: String,
    val albumCount: Int = 0,
    val songCount: Int = 0,
    val artworkUri: String? = null,
)

@Serializable
data class Genre(
    val name: String,
    val songCount: Int = 0,
    val totalDurationMs: Long = 0L,
)

@Serializable
data class FolderItem(
    val path: String,
    val displayName: String,
    val songCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val isSafUri: Boolean = false,
)

@Serializable
data class Playlist(
    val id: Long,
    val name: String,
    val isSmart: Boolean = false,
    val smartRule: SmartPlaylistRule? = null,
    val songCount: Int = 0,
    val totalDurationMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val artworkUri: String? = null,
)

@Serializable
enum class SmartPlaylistType {
    RECENTLY_ADDED,
    MOST_PLAYED,
    NEVER_PLAYED,
    BY_ARTIST,
    BY_YEAR,
    BY_GENRE,
    FAVORITES,
    RECENTLY_PLAYED,
}

@Serializable
data class SmartPlaylistRule(
    val type: SmartPlaylistType,
    val filterValue: String = "",
    val limit: Int = 50,
)
