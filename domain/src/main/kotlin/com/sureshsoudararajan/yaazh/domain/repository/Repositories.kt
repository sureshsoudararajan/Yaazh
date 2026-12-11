package com.sureshsoudararajan.yaazh.domain.repository

import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.AudioEffectsState
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.FolderItem
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.LyricsBatchProgress
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.MetadataEditRequest
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.PlaybackStats
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    val appearancePreferences: Flow<AppearancePreferences>
    val playbackPreferences: Flow<PlaybackPreferences>
    val excludedFolders: Flow<Set<String>>
    val safTreeUris: Flow<Set<String>>
    val songSortOrder: Flow<SortOrder>

    suspend fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences)
    suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences)
    suspend fun setExcludedFolders(folders: Set<String>)
    suspend fun addSafTreeUri(uri: String)
    suspend fun removeSafTreeUri(uri: String)
    suspend fun setSongSortOrder(sortOrder: SortOrder)
    suspend fun resetAllPreferences()
}

interface LibraryRepository {
    fun observeSongs(sortOrder: SortOrder = SortOrder.TITLE_ASC): Flow<List<Song>>
    fun observeAlbums(): Flow<List<Album>>
    fun observeArtists(): Flow<List<Artist>>
    fun observeGenres(): Flow<List<Genre>>
    fun observeFolders(): Flow<List<FolderItem>>
    fun observeRecentlyAdded(limit: Int = 50): Flow<List<Song>>
    fun observeRecentlyPlayed(limit: Int = 50): Flow<List<Song>>
    fun observeMostPlayed(limit: Int = 50): Flow<List<Song>>
    fun observeFavorites(): Flow<List<Song>>
    fun observeDownloads(): Flow<List<Song>>
    fun observeLargeFiles(minSizeBytes: Long): Flow<List<Song>>
    fun observeSongsByAlbum(albumId: Long): Flow<List<Song>>
    fun observeSongsByArtist(artistId: Long): Flow<List<Song>>
    fun observeAlbumsByArtist(artistId: Long): Flow<List<Album>>
    fun observeSongsByGenre(genre: String): Flow<List<Song>>
    fun observeSongsByFolder(folderPath: String): Flow<List<Song>>
    fun observeScanProgress(): Flow<ScanProgress>
    fun observePlaybackStats(): Flow<PlaybackStats>
    fun observeSongById(songId: Long): Flow<Song?>
    fun observeSongCount(): Flow<Int>

    suspend fun getSongById(songId: Long): Song?
    suspend fun restoreLastPlayback(autoPlayOverride: Boolean? = null): Boolean
    suspend fun scanLibrary(forceRebuild: Boolean = false)
    suspend fun toggleFavorite(songId: Long)
    suspend fun setFavorite(songIds: List<Long>, favorite: Boolean)
    suspend fun setRating(songId: Long, rating: Int)
    suspend fun recordPlayback(songId: Long, listenedMs: Long)
    suspend fun addListeningTime(songId: Long, deltaMs: Long)
    suspend fun renameSongFile(songId: Long, newFileName: String): AppResult<Song>
    suspend fun deleteSongs(songIds: List<Long>): DeleteSongsResult
    suspend fun confirmSongsDeleted(songIds: List<Long>): Int
    suspend fun findDuplicates(): List<List<Song>>
}

sealed interface DeleteSongsResult {
    data class Deleted(val count: Int) : DeleteSongsResult
    data class RequiresConfirmation(
        val intentSender: Any,
        val pendingSongIds: List<Long>,
        val deferredSongIds: List<Long> = emptyList(),
    ) : DeleteSongsResult
    data class Error(val message: String) : DeleteSongsResult
}

interface PlaybackRepository {
    val playbackState: Flow<PlaybackState>
    val decoderDiagnostics: Flow<DecoderDiagnostics>
    val isServiceActive: Flow<Boolean>
    fun observeAccuratePosition(intervalMs: Long = 35L): Flow<Long>

    fun playSongs(songs: List<Song>, startIndex: Int = 0)
    fun playNext(songs: List<Song>)
    fun addToQueue(songs: List<Song>)
    fun removeFromQueue(index: Int)
    fun moveQueueItem(fromIndex: Int, toIndex: Int)
    fun clearQueue()
    fun togglePlayPause()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun skipToNext()
    fun skipToPrevious()
    fun skipToQueueIndex(index: Int)
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun setRepeatMode(mode: RepeatMode)
    fun setPlaybackSpeed(speed: Float)
    fun setPitch(pitch: Float)
    fun setSleepTimer(durationMs: Long?)
    fun playExternalUri(uriString: String, displayTitle: String? = null)
    fun clearError()
}

interface EqualizerRepository {
    val audioEffectsState: Flow<AudioEffectsState>
    fun observePresets(): Flow<List<EqualizerPreset>>

    suspend fun setEqualizerEnabled(enabled: Boolean)
    suspend fun setBandLevel(bandIndex: Int, levelMb: Int)
    suspend fun applyPreset(preset: EqualizerPreset)
    suspend fun saveCustomPreset(name: String, bandLevelsMb: List<Int>): AppResult<EqualizerPreset>
    suspend fun renamePreset(presetId: Long, newName: String): AppResult<Unit>
    suspend fun deletePreset(presetId: Long): AppResult<Unit>
    suspend fun setBassBoost(enabled: Boolean, strength: Int)
    suspend fun setVirtualizer(enabled: Boolean, strength: Int)
    suspend fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int)
    suspend fun setBalance(balance: Float)
    suspend fun setMonoEnabled(enabled: Boolean)
    suspend fun setReplayGainMode(mode: ReplayGainMode)
    suspend fun setVolumeBoostDb(db: Float)
}

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistSongs(playlistId: Long): Flow<List<Song>>

    suspend fun createPlaylist(name: String, songIds: List<Long> = emptyList()): AppResult<Long>
    suspend fun createSmartPlaylist(name: String, rule: SmartPlaylistRule): AppResult<Long>
    suspend fun renamePlaylist(playlistId: Long, newName: String): AppResult<Unit>
    suspend fun deletePlaylist(playlistId: Long): AppResult<Unit>
    suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>): AppResult<Unit>
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long): AppResult<Unit>
    suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>): AppResult<Unit>
    suspend fun importM3uPlaylist(uriString: String, playlistName: String): AppResult<Long>
    suspend fun exportM3uPlaylist(playlistId: Long, destinationUriString: String): AppResult<Int>
}

interface SearchRepository {
    fun search(query: String): Flow<SearchResults>
    fun observeRecentSearches(): Flow<List<String>>
    suspend fun saveSearchQuery(query: String)
    suspend fun deleteSearchQuery(query: String)
    suspend fun clearSearchHistory()
}

data class SearchResults(
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
)

data class LyricsQuery(
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationSec: Int = 0,
    val featuredArtists: List<String> = emptyList(),
    val freeTextFallbackQuery: String = "",
)

sealed interface LyricsProviderResult {
    data class Found(val candidate: LyricsSearchCandidate) : LyricsProviderResult
    data object NotFound : LyricsProviderResult
    data class NetworkError(val message: String, val cause: Throwable? = null) : LyricsProviderResult
}

/**
 * Pluggable online lyrics provider contract.
 */
interface LyricsProvider {
    val providerId: String
    suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult
    suspend fun search(query: LyricsQuery): List<LyricsSearchCandidate>
}

interface LyricsRepository {
    suspend fun loadLyricsForSong(song: Song): LyricsData?
    suspend fun refreshLyricsForSong(song: Song): AppResult<LyricsData>
    suspend fun importLrcFile(songId: Long, uriString: String): AppResult<LyricsData>
    suspend fun saveManualLyrics(songId: Long, rawText: String): AppResult<LyricsData>
    suspend fun searchOnlineLyrics(
        song: Song,
        titleQuery: String,
        artistQuery: String,
    ): AppResult<List<LyricsSearchCandidate>>
    suspend fun saveManualCandidate(song: Song, candidate: LyricsSearchCandidate): AppResult<LyricsData>
    suspend fun fetchOnlineLyrics(song: Song, customQuery: String? = null): AppResult<LyricsData>
    suspend fun prefetchForSong(song: Song)
    suspend fun clearLyricsCache(): Int
    fun observeSongIdsWithLyrics(): Flow<Set<Long>>
    fun observeBatchProgress(): Flow<LyricsBatchProgress>
    fun startBatchFetch()
    fun pauseBatchFetch()
    fun resumeBatchFetch()
    fun cancelBatchFetch()
}

interface MetadataRepository {
    suspend fun readFullMetadata(song: Song): AppResult<MetadataEditRequest>
    suspend fun writeMetadata(request: MetadataEditRequest): AppResult<Song>
}
