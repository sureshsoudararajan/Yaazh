package com.sureshsoudararajan.yaazh.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.sureshsoudararajan.yaazh.core.database.entity.AlbumAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.ArtistAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.GenreAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongWithStatsRow
import kotlinx.coroutines.flow.Flow

private const val SQL_BATCH_SIZE = 500

@Dao
interface SongDao {
    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.title COLLATE NOCASE ASC
        """
    )
    fun observeAllByTitleAsc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.title COLLATE NOCASE DESC
        """
    )
    fun observeAllByTitleDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.artist COLLATE NOCASE ASC, songs.title COLLATE NOCASE ASC
        """
    )
    fun observeAllByArtistAsc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.album COLLATE NOCASE ASC, songs.disc_number ASC, songs.track_number ASC
        """
    )
    fun observeAllByAlbumAsc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.duration_ms DESC
        """
    )
    fun observeAllByDurationDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.date_added_sec DESC
        """
    )
    fun observeAllByDateAddedDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY COALESCE(song_stats.play_count, 0) DESC, songs.title COLLATE NOCASE ASC
        """
    )
    fun observeAllByPlayCountDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.year DESC, songs.title COLLATE NOCASE ASC
        """
    )
    fun observeAllByYearDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.file_size_bytes DESC
        """
    )
    fun observeAllBySizeDesc(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        ORDER BY songs.date_added_sec DESC
        LIMIT :limit
        """
    )
    fun observeRecentlyAdded(limit: Int): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, song_stats.play_count AS play_count, song_stats.last_played_ms AS last_played_ms
        FROM songs
        INNER JOIN song_stats ON songs.id = song_stats.song_id
        WHERE song_stats.last_played_ms > 0
        ORDER BY song_stats.last_played_ms DESC
        LIMIT :limit
        """
    )
    fun observeRecentlyPlayed(limit: Int): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, song_stats.play_count AS play_count, song_stats.last_played_ms AS last_played_ms
        FROM songs
        INNER JOIN song_stats ON songs.id = song_stats.song_id
        WHERE song_stats.play_count > 0
        ORDER BY song_stats.play_count DESC, song_stats.last_played_ms DESC
        LIMIT :limit
        """
    )
    fun observeMostPlayed(limit: Int): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.is_favorite = 1
        ORDER BY songs.title COLLATE NOCASE ASC
        """
    )
    fun observeFavorites(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE LOWER(songs.file_path) LIKE '%/download/%'
           OR LOWER(songs.file_path) LIKE '%/downloads/%'
           OR LOWER(songs.file_path) LIKE '%!%2fdownload!%2f%' ESCAPE '!'
           OR LOWER(songs.file_path) LIKE '%!%2fdownloads!%2f%' ESCAPE '!'
           OR LOWER(songs.file_path) LIKE '%!%3adownload!%2f%' ESCAPE '!'
           OR LOWER(songs.file_path) LIKE '%!%3adownloads!%2f%' ESCAPE '!'
        ORDER BY songs.date_added_sec DESC
        """
    )
    fun observeDownloads(): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.file_size_bytes >= :minSizeBytes
        ORDER BY songs.file_size_bytes DESC
        """
    )
    fun observeLargeFiles(minSizeBytes: Long): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.album_id = :albumId
        ORDER BY songs.disc_number ASC, songs.track_number ASC, songs.title COLLATE NOCASE ASC
        """
    )
    fun observeSongsByAlbum(albumId: Long): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.artist_id = :artistId
        ORDER BY songs.album COLLATE NOCASE ASC, songs.disc_number ASC, songs.track_number ASC
        """
    )
    fun observeSongsByArtist(artistId: Long): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE LOWER(songs.genre) = LOWER(:genre)
        ORDER BY songs.title COLLATE NOCASE ASC
        """
    )
    fun observeSongsByGenre(genre: String): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.file_path LIKE :escapedFolderPrefix || '/%' ESCAPE '!'
          AND songs.file_path NOT LIKE :escapedFolderPrefix || '/%/%' ESCAPE '!'
        ORDER BY songs.title COLLATE NOCASE ASC
        """
    )
    fun observeSongsByFolderPrefix(escapedFolderPrefix: String): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT album_id, MAX(album) AS album,
               COALESCE(NULLIF(MAX(album_artist), ''), MAX(artist)) AS artist,
               MAX(artist_id) AS artist_id,
               MAX(year) AS year, COUNT(*) AS song_count, SUM(duration_ms) AS total_duration_ms,
               MAX(artwork_uri) AS artwork_uri
        FROM songs
        GROUP BY album_id, album COLLATE NOCASE
        ORDER BY album COLLATE NOCASE ASC
        """
    )
    fun observeAlbums(): Flow<List<AlbumAggregationRow>>

    @Query(
        """
        SELECT album_id, MAX(album) AS album,
               COALESCE(NULLIF(MAX(album_artist), ''), MAX(artist)) AS artist,
               MAX(artist_id) AS artist_id,
               MAX(year) AS year, COUNT(*) AS song_count, SUM(duration_ms) AS total_duration_ms,
               MAX(artwork_uri) AS artwork_uri
        FROM songs
        WHERE artist_id = :artistId
        GROUP BY album_id, album COLLATE NOCASE
        ORDER BY year DESC, album COLLATE NOCASE ASC
        """
    )
    fun observeAlbumsByArtist(artistId: Long): Flow<List<AlbumAggregationRow>>

    @Query(
        """
        SELECT artist_id, MAX(artist) AS artist, COUNT(DISTINCT album_id) AS album_count,
               COUNT(*) AS song_count, MAX(artwork_uri) AS artwork_uri
        FROM songs
        GROUP BY artist_id, artist COLLATE NOCASE
        ORDER BY artist COLLATE NOCASE ASC
        """
    )
    fun observeArtists(): Flow<List<ArtistAggregationRow>>

    @Query(
        """
        SELECT MAX(genre) AS genre, COUNT(*) AS song_count, SUM(duration_ms) AS total_duration_ms
        FROM songs
        WHERE genre != ''
        GROUP BY genre COLLATE NOCASE
        ORDER BY genre COLLATE NOCASE ASC
        """
    )
    fun observeGenres(): Flow<List<GenreAggregationRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        JOIN songs_fts ON songs.id = songs_fts.rowid
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs_fts MATCH :ftsQuery
        ORDER BY songs.title COLLATE NOCASE ASC
        LIMIT 200
        """
    )
    fun searchSongsFts(ftsQuery: String): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.title LIKE '%' || :query || '%'
           OR songs.artist LIKE '%' || :query || '%'
           OR songs.album LIKE '%' || :query || '%'
           OR songs.genre LIKE '%' || :query || '%'
           OR songs.file_path LIKE '%' || :query || '%'
        ORDER BY songs.title COLLATE NOCASE ASC
        LIMIT 200
        """
    )
    fun searchSongsLike(query: String): Flow<List<SongWithStatsRow>>

    @Query(
        """
        SELECT songs.*, COALESCE(song_stats.play_count, 0) AS play_count,
               COALESCE(song_stats.last_played_ms, 0) AS last_played_ms
        FROM songs
        LEFT JOIN song_stats ON songs.id = song_stats.song_id
        WHERE songs.id = :songId
        LIMIT 1
        """
    )
    fun observeById(songId: Long): Flow<SongWithStatsRow?>

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    suspend fun getById(songId: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE content_uri = :contentUri LIMIT 1")
    suspend fun getByContentUri(contentUri: String): SongEntity?

    @Query("SELECT * FROM songs")
    suspend fun getAllSnapshot(): List<SongEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(songs: List<SongEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(song: SongEntity): Long

    /**
     * Inserts or updates [songs] without `OnConflictStrategy.REPLACE`, because SQLite `REPLACE`
     * executes a delete before insert and cascades away playlists, lyrics, stats, and history.
     */
    @Transaction
    suspend fun upsertAll(songs: List<SongEntity>) {
        if (songs.isEmpty()) return
        val rowIds = insertAllIgnore(songs)
        val toUpdate = ArrayList<SongEntity>()
        songs.forEachIndexed { index, song ->
            if (rowIds.getOrNull(index) == -1L) {
                val resolved = when {
                    song.id > 0L && getById(song.id) != null -> song
                    else -> getByContentUri(song.contentUri)?.let { existing ->
                        song.copy(id = existing.id)
                    }
                }
                if (resolved != null) {
                    toUpdate.add(resolved)
                }
            }
        }
        if (toUpdate.isNotEmpty()) {
            updateAll(toUpdate)
        }
    }

    /**
     * Inserts or updates a single [song] in place without triggering `ON DELETE CASCADE`.
     */
    @Transaction
    suspend fun upsert(song: SongEntity): Long {
        val insertedId = insertIgnore(song)
        if (insertedId != -1L) return insertedId
        val resolved = when {
            song.id > 0L && getById(song.id) != null -> song
            else -> getByContentUri(song.contentUri)?.let { existing ->
                song.copy(id = existing.id)
            }
        } ?: return -1L
        update(resolved)
        return resolved.id
    }

    @Update
    suspend fun update(song: SongEntity)

    @Update
    suspend fun updateAll(songs: List<SongEntity>)

    @Transaction
    suspend fun applyScanBatch(inserts: List<SongEntity>, updates: List<SongEntity>) {
        if (inserts.isNotEmpty()) upsertAll(inserts)
        if (updates.isNotEmpty()) updateAll(updates)
    }

    @Query("UPDATE songs SET is_favorite = NOT is_favorite WHERE id = :songId")
    suspend fun toggleFavorite(songId: Long)

    @Query("UPDATE songs SET is_favorite = :favorite WHERE id IN (:songIds)")
    suspend fun setFavoriteChunk(songIds: List<Long>, favorite: Boolean)

    @Transaction
    suspend fun setFavorite(songIds: List<Long>, favorite: Boolean) {
        if (songIds.isEmpty()) return
        songIds.chunked(SQL_BATCH_SIZE).forEach { setFavoriteChunk(it, favorite) }
    }

    @Query("UPDATE songs SET rating = :rating WHERE id = :songId")
    suspend fun setRating(songId: Long, rating: Int)

    @Query("DELETE FROM songs WHERE id IN (:songIds)")
    suspend fun deleteByIdsChunk(songIds: List<Long>): Int

    @Transaction
    suspend fun deleteByIds(songIds: List<Long>): Int {
        if (songIds.isEmpty()) return 0
        return songIds.chunked(SQL_BATCH_SIZE).sumOf { deleteByIdsChunk(it) }
    }

    @Transaction
    suspend fun deleteMissingByUris(validUris: List<String>): Int {
        if (validUris.isEmpty()) {
            val all = getAllSnapshot()
            clearAll()
            return all.size
        }
        val validSet = validUris.toHashSet()
        val missingIds = getAllSnapshot()
            .asSequence()
            .filter { it.contentUri !in validSet }
            .map { it.id }
            .toList()
        return deleteByIds(missingIds)
    }

    @Query("DELETE FROM songs")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM songs")
    fun observeSongCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(file_size_bytes), 0) FROM songs")
    fun observeTotalStorageBytes(): Flow<Long>

    @Transaction
    suspend fun replaceAll(songs: List<SongEntity>) {
        clearAll()
        upsertAll(songs)
    }
}
