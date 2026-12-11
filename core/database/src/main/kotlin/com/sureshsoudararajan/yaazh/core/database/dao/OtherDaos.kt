package com.sureshsoudararajan.yaazh.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaybackHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistSongCrossRef
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistSummaryRow
import com.sureshsoudararajan.yaazh.core.database.entity.SearchHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongStatsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongWithStatsRow
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updated_at_ms DESC, name COLLATE NOCASE ASC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    fun observePlaylistById(playlistId: Long): Flow<PlaylistEntity?>

    @Query(
        """
        SELECT playlists.*,
               COUNT(songs.id) AS song_count,
               COALESCE(SUM(songs.duration_ms), 0) AS total_duration_ms,
               (
                   SELECT s2.artwork_uri FROM songs s2
                   INNER JOIN playlist_songs ps2 ON s2.id = ps2.song_id
                   WHERE ps2.playlist_id = playlists.id AND s2.artwork_uri IS NOT NULL
                   ORDER BY ps2.position ASC LIMIT 1
               ) AS artwork_uri
        FROM playlists
        LEFT JOIN playlist_songs ON playlists.id = playlist_songs.playlist_id
        LEFT JOIN songs ON playlist_songs.song_id = songs.id
        GROUP BY playlists.id
        ORDER BY playlists.updated_at_ms DESC, playlists.name COLLATE NOCASE ASC
        """
    )
    fun observePlaylistSummaries(): Flow<List<PlaylistSummaryRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        INNER JOIN playlist_songs ON songs.id = playlist_songs.song_id
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE playlist_songs.playlist_id = :playlistId
        ORDER BY playlist_songs.position ASC
        """
    )
    fun observePlaylistSongs(playlistId: Long): Flow<List<SongWithStatsRow>>

    @Query("SELECT COUNT(*) FROM playlist_songs WHERE playlist_id = :playlistId")
    suspend fun getSongCount(playlistId: Long): Int

    @Query(
        """
        SELECT COALESCE(SUM(songs.duration_ms), 0) FROM songs
        INNER JOIN playlist_songs ON songs.id = playlist_songs.song_id
        WHERE playlist_songs.playlist_id = :playlistId
        """
    )
    suspend fun getTotalDurationMs(playlistId: Long): Long

    @Query(
        """
        SELECT songs.artwork_uri FROM songs
        INNER JOIN playlist_songs ON songs.id = playlist_songs.song_id
        WHERE playlist_songs.playlist_id = :playlistId AND songs.artwork_uri IS NOT NULL
        ORDER BY playlist_songs.position ASC LIMIT 1
        """
    )
    suspend fun getFirstArtworkUri(playlistId: Long): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :newName, updated_at_ms = :updatedAtMs WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String, updatedAtMs: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistSongs(refs: List<PlaylistSongCrossRef>)

    @Query("DELETE FROM playlist_songs WHERE playlist_id = :playlistId AND song_id = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long)

    @Query("DELETE FROM playlist_songs WHERE playlist_id = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: Long)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlist_id = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int

    @Transaction
    suspend fun replacePlaylistOrder(playlistId: Long, orderedSongIds: List<Long>, nowMs: Long) {
        clearPlaylistSongs(playlistId)
        val refs = orderedSongIds.distinct().mapIndexed { idx, songId ->
            PlaylistSongCrossRef(
                playlistId = playlistId,
                songId = songId,
                position = idx,
                addedAtMs = nowMs,
            )
        }
        insertPlaylistSongs(refs)
    }
}

@Dao
interface PlaybackHistoryDao {
    @Insert
    suspend fun insert(entry: PlaybackHistoryEntity): Long

    @Query("UPDATE playback_history SET duration_listened_ms = duration_listened_ms + :deltaMs WHERE id = :historyId")
    suspend fun addListeningTime(historyId: Long, deltaMs: Long)

    @Query("SELECT COUNT(*) FROM playback_history")
    fun observeTotalPlays(): Flow<Int>

    @Query("SELECT COALESCE(SUM(duration_listened_ms), 0) FROM playback_history")
    fun observeTotalListeningTimeMs(): Flow<Long>
}

@Dao
interface EqualizerPresetDao {
    @Query("SELECT * FROM equalizer_presets ORDER BY is_built_in DESC, name COLLATE NOCASE ASC")
    fun observePresets(): Flow<List<EqualizerPresetEntity>>

    @Query("SELECT * FROM equalizer_presets WHERE id = :presetId LIMIT 1")
    suspend fun getById(presetId: Long): EqualizerPresetEntity?

    @Query("SELECT * FROM equalizer_presets WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getByNameIgnoreCase(name: String): EqualizerPresetEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(presets: List<EqualizerPresetEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(preset: EqualizerPresetEntity): Long

    @Query("UPDATE equalizer_presets SET band_levels_json = :bandLevelsJson WHERE id = :presetId AND is_built_in = 0")
    suspend fun updateCustomPresetBands(presetId: Long, bandLevelsJson: String): Int

    /**
     * Inserts or updates a custom preset without `OnConflictStrategy.REPLACE` so built-in
     * presets matching by name (case-insensitively) can never be overwritten.
     * Returns `-1L` if [preset] conflicts with an existing built-in preset.
     */
    @Transaction
    suspend fun saveCustomPresetSafely(preset: EqualizerPresetEntity): Long {
        val trimmedName = preset.name.trim()
        val existing = getByNameIgnoreCase(trimmedName)
        if (existing != null) {
            if (existing.isBuiltIn) return -1L
            updateCustomPresetBands(existing.id, preset.bandLevelsJson)
            return existing.id
        }
        return insertIgnore(preset.copy(name = trimmedName, isBuiltIn = false))
    }

    @Query("UPDATE equalizer_presets SET name = :newName WHERE id = :presetId AND is_built_in = 0")
    suspend fun renameCustomPreset(presetId: Long, newName: String): Int

    @Query("DELETE FROM equalizer_presets WHERE id = :presetId AND is_built_in = 0")
    suspend fun deleteCustomPreset(presetId: Long): Int
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics WHERE song_id = :songId LIMIT 1")
    suspend fun getForSong(songId: Long): LyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LyricsEntity)

    @Query("DELETE FROM lyrics WHERE song_id = :songId")
    suspend fun deleteForSong(songId: Long)

    @Query("DELETE FROM lyrics")
    suspend fun clearAll()
}

@Dao
interface LyricsCacheDao {
    @Query("SELECT * FROM lyrics_cache WHERE cache_key = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): LyricsCacheEntity?

    @Query("SELECT * FROM lyrics_cache WHERE song_id = :songId AND source = 'manual' LIMIT 1")
    suspend fun getManualForSong(songId: Long): LyricsCacheEntity?

    @Query("SELECT * FROM lyrics_cache WHERE song_id = :songId LIMIT 1")
    suspend fun getForSongId(songId: Long): LyricsCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LyricsCacheEntity)

    @Query("DELETE FROM lyrics_cache WHERE cache_key = :cacheKey")
    suspend fun deleteByKey(cacheKey: String)

    @Query("DELETE FROM lyrics_cache WHERE song_id = :songId AND source != 'manual'")
    suspend fun deleteNonManualForSong(songId: Long)

    @Query("DELETE FROM lyrics_cache")
    suspend fun clearAll(): Int

    @Query(
        """
        SELECT DISTINCT song_id FROM lyrics_cache
        WHERE source != 'negative' AND (content != '' OR instrumental = 1)
        UNION
        SELECT DISTINCT song_id FROM lyrics
        WHERE raw_text != ''
        """
    )
    fun observeSongIdsWithLyrics(): Flow<List<Long>>
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT query FROM search_history ORDER BY searched_at_ms DESC LIMIT 25")
    fun observeRecentSearches(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface SongStatsDao {
    @Query("SELECT * FROM song_stats")
    fun observeAll(): Flow<List<SongStatsEntity>>

    @Query("SELECT * FROM song_stats")
    suspend fun getAllSnapshot(): List<SongStatsEntity>

    @Query("SELECT * FROM song_stats WHERE song_id = :songId LIMIT 1")
    suspend fun getBySongId(songId: Long): SongStatsEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(stats: SongStatsEntity): Long

    @Query("UPDATE song_stats SET play_count = play_count + 1, last_played_ms = :playedAtMs WHERE song_id = :songId")
    suspend fun incrementExisting(songId: Long, playedAtMs: Long): Int

    @Transaction
    suspend fun incrementPlayCount(songId: Long, playedAtMs: Long) {
        val inserted = insertIgnore(SongStatsEntity(songId = songId, playCount = 1, lastPlayedMs = playedAtMs))
        if (inserted == -1L) {
            incrementExisting(songId, playedAtMs)
        }
    }
}
