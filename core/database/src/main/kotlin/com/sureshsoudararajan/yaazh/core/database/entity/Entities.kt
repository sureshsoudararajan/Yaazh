package com.sureshsoudararajan.yaazh.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["content_uri"], unique = true),
        Index(value = ["file_path"]),
        Index(value = ["album_id"]),
        Index(value = ["artist_id"]),
        Index(value = ["genre"]),
        Index(value = ["date_added_sec"]),
        Index(value = ["is_favorite"]),
        Index(value = ["file_size_bytes"]),
    ],
)
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String = "",
    @ColumnInfo(name = "album_id") val albumId: Long = 0L,
    @ColumnInfo(name = "artist_id") val artistId: Long = 0L,
    @ColumnInfo(name = "genre") val genre: String = "",
    @ColumnInfo(name = "year") val year: Int = 0,
    @ColumnInfo(name = "track_number") val trackNumber: Int = 0,
    @ColumnInfo(name = "disc_number") val discNumber: Int = 0,
    @ColumnInfo(name = "composer") val composer: String = "",
    @ColumnInfo(name = "duration_ms") val durationMs: Long = 0L,
    @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long = 0L,
    @ColumnInfo(name = "file_path") val filePath: String = "",
    @ColumnInfo(name = "content_uri") val contentUri: String,
    @ColumnInfo(name = "artwork_uri") val artworkUri: String? = null,
    @ColumnInfo(name = "mime_type") val mimeType: String = "",
    @ColumnInfo(name = "audio_format") val audioFormatName: String = "UNKNOWN",
    @ColumnInfo(name = "codec") val codec: String = "",
    @ColumnInfo(name = "bitrate_kbps") val bitrateKbps: Int = 0,
    @ColumnInfo(name = "sample_rate_hz") val sampleRateHz: Int = 0,
    @ColumnInfo(name = "bit_depth") val bitDepth: Int? = null,
    @ColumnInfo(name = "channel_count") val channelCount: Int = 2,
    @ColumnInfo(name = "replay_gain_track_db") val replayGainTrackDb: Float? = null,
    @ColumnInfo(name = "replay_gain_album_db") val replayGainAlbumDb: Float? = null,
    @ColumnInfo(name = "date_added_sec") val dateAddedSec: Long = 0L,
    @ColumnInfo(name = "date_modified_sec") val dateModifiedSec: Long = 0L,
    @ColumnInfo(name = "is_favorite") val isFavorite: Boolean = false,
    @ColumnInfo(name = "rating") val rating: Int = 0,
    @ColumnInfo(name = "file_hash") val fileHash: String = "",
)

@Entity(
    tableName = "song_stats",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["play_count"]),
        Index(value = ["last_played_ms"]),
    ],
)
data class SongStatsEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "play_count") val playCount: Int = 0,
    @ColumnInfo(name = "last_played_ms") val lastPlayedMs: Long = 0L,
)

data class SongWithStatsRow(
    @Embedded val song: SongEntity,
    @ColumnInfo(name = "play_count") val playCount: Int = 0,
    @ColumnInfo(name = "last_played_ms") val lastPlayedMs: Long = 0L,
)

@Fts4(contentEntity = SongEntity::class)
@Entity(tableName = "songs_fts")
data class SongFtsEntity(
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_artist") val albumArtist: String,
    @ColumnInfo(name = "genre") val genre: String,
    @ColumnInfo(name = "file_path") val filePath: String,
)

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["name"])],
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "is_smart") val isSmart: Boolean = false,
    @ColumnInfo(name = "smart_rule_json") val smartRuleJson: String? = null,
    @ColumnInfo(name = "created_at_ms") val createdAtMs: Long = 0L,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long = 0L,
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlist_id", "song_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlist_id", "position"]),
        Index(value = ["song_id"]),
    ],
)
data class PlaylistSongCrossRef(
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "position") val position: Int,
    @ColumnInfo(name = "added_at_ms") val addedAtMs: Long = 0L,
)

@Entity(
    tableName = "playback_history",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["song_id"]),
        Index(value = ["played_at_ms"]),
    ],
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "played_at_ms") val playedAtMs: Long,
    @ColumnInfo(name = "duration_listened_ms") val durationListenedMs: Long,
)

@Entity(
    tableName = "equalizer_presets",
    indices = [Index(value = ["name"], unique = true)],
)
data class EqualizerPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "band_levels_json") val bandLevelsJson: String,
    @ColumnInfo(name = "is_built_in") val isBuiltIn: Boolean = false,
)

@Entity(
    tableName = "lyrics",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LyricsEntity(
    @PrimaryKey @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "is_synchronized") val isSynchronized: Boolean,
    @ColumnInfo(name = "raw_text") val rawText: String,
    @ColumnInfo(name = "source_label") val sourceLabel: String,
    @ColumnInfo(name = "updated_at_ms") val updatedAtMs: Long,
)

@Entity(tableName = "lyrics_cache")
data class LyricsCacheEntity(
    @PrimaryKey @ColumnInfo(name = "cache_key") val cacheKey: String,
    @ColumnInfo(name = "song_id") val songId: Long,
    @ColumnInfo(name = "file_uri_or_path") val fileUriOrPath: String,
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "lrclib_id") val lrclibId: Long? = null,
    @ColumnInfo(name = "synced") val synced: Boolean = false,
    @ColumnInfo(name = "content") val content: String = "",
    @ColumnInfo(name = "instrumental") val instrumental: Boolean = false,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long = 0L,
    @ColumnInfo(name = "expires_at") val expiresAt: Long? = null,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey @ColumnInfo(name = "query") val query: String,
    @ColumnInfo(name = "searched_at_ms") val searchedAtMs: Long,
)

data class AlbumAggregationRow(
    @ColumnInfo(name = "album_id") val albumId: Long,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "artist_id") val artistId: Long,
    @ColumnInfo(name = "year") val year: Int,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "total_duration_ms") val totalDurationMs: Long,
    @ColumnInfo(name = "artwork_uri") val artworkUri: String?,
)

data class ArtistAggregationRow(
    @ColumnInfo(name = "artist_id") val artistId: Long,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album_count") val albumCount: Int,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "artwork_uri") val artworkUri: String?,
)

data class GenreAggregationRow(
    @ColumnInfo(name = "genre") val genre: String,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "total_duration_ms") val totalDurationMs: Long,
)

data class PlaylistSummaryRow(
    @Embedded val playlist: PlaylistEntity,
    @ColumnInfo(name = "song_count") val songCount: Int,
    @ColumnInfo(name = "total_duration_ms") val totalDurationMs: Long,
    @ColumnInfo(name = "artwork_uri") val artworkUri: String?,
)
