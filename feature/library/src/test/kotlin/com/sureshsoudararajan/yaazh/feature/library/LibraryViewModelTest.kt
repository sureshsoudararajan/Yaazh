package com.sureshsoudararajan.yaazh.feature.library

import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DistributionCapabilities
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.FolderItem
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.LyricsBatchProgress
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.PlaybackStats
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.DeleteSongsResult
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `fdroid capabilities disable all-files access and chained delete prompt handles approval and cancellation`() = runTest {
        val confirmedIds = mutableListOf<Long>()
        val firstToken = Any()
        val secondToken = Any()

        val libraryRepo = object : LibraryRepository {
            override fun observeSongs(sortOrder: SortOrder) = flowOf(emptyList<Song>())
            override fun observeAlbums() = flowOf(emptyList<Album>())
            override fun observeArtists() = flowOf(emptyList<Artist>())
            override fun observeGenres() = flowOf(emptyList<Genre>())
            override fun observeFolders() = flowOf(emptyList<FolderItem>())
            override fun observeRecentlyAdded(limit: Int) = flowOf(emptyList<Song>())
            override fun observeRecentlyPlayed(limit: Int) = flowOf(emptyList<Song>())
            override fun observeMostPlayed(limit: Int) = flowOf(emptyList<Song>())
            override fun observeFavorites() = flowOf(emptyList<Song>())
            override fun observeDownloads() = flowOf(emptyList<Song>())
            override fun observeLargeFiles(minSizeBytes: Long) = flowOf(emptyList<Song>())
            override fun observeSongsByAlbum(albumId: Long) = flowOf(emptyList<Song>())
            override fun observeSongsByArtist(artistId: Long) = flowOf(emptyList<Song>())
            override fun observeAlbumsByArtist(artistId: Long) = flowOf(emptyList<Album>())
            override fun observeSongsByGenre(genre: String) = flowOf(emptyList<Song>())
            override fun observeSongsByFolder(folderPath: String) = flowOf(emptyList<Song>())
            override fun observeScanProgress() = flowOf(ScanProgress())
            override fun observePlaybackStats() = flowOf(PlaybackStats())
            override fun observeSongById(songId: Long) = flowOf<Song?>(null)
            override fun observeSongCount() = flowOf(0)
            override suspend fun getSongById(songId: Long) = null
            override suspend fun restoreLastPlayback(autoPlayOverride: Boolean?) = false
            override suspend fun scanLibrary(forceRebuild: Boolean) = Unit
            override suspend fun toggleFavorite(songId: Long) = Unit
            override suspend fun setFavorite(songIds: List<Long>, favorite: Boolean) = Unit
            override suspend fun setRating(songId: Long, rating: Int) = Unit
            override suspend fun recordPlayback(songId: Long, listenedMs: Long) = Unit
            override suspend fun addListeningTime(songId: Long, deltaMs: Long) = Unit
            override suspend fun renameSongFile(songId: Long, newFileName: String) = AppResult.Error("unused")
            override suspend fun deleteSongs(songIds: List<Long>): DeleteSongsResult = when (songIds) {
                listOf(1L, 2L) -> DeleteSongsResult.RequiresConfirmation(
                    intentSender = firstToken,
                    pendingSongIds = listOf(1L),
                    deferredSongIds = listOf(2L),
                )
                listOf(2L) -> DeleteSongsResult.RequiresConfirmation(
                    intentSender = secondToken,
                    pendingSongIds = listOf(2L),
                    deferredSongIds = emptyList(),
                )
                else -> DeleteSongsResult.Deleted(0)
            }
            override suspend fun confirmSongsDeleted(songIds: List<Long>): Int {
                confirmedIds.addAll(songIds)
                return songIds.size
            }
            override suspend fun findDuplicates() = emptyList<List<Song>>()
        }

        val vm = LibraryViewModel(
            libraryRepository = libraryRepo,
            lyricsRepository = fakeLyricsRepo(),
            playbackRepository = fakePlaybackRepo(),
            playlistRepository = fakePlaylistRepo(),
            preferencesRepository = fakePrefsRepo(),
            distributionCapabilities = object : DistributionCapabilities {
                override val supportsAllFilesAccess: Boolean = false
            },
        )

        val collector = backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }

        assertFalse(vm.uiState.value.supportsAllFilesAccess)

        vm.toggleSelection(1L)
        vm.selectCategory(LibraryCategory.ALBUMS)
        assertTrue(vm.uiState.value.selectedSongIds.isEmpty())

        vm.deleteSongs(listOf(1L, 2L))
        assertEquals(firstToken, vm.uiState.value.pendingDeleteRequest?.intentSender)
        vm.consumePendingDeleteRequest()
        assertNull(vm.uiState.value.pendingDeleteRequest)

        vm.onSystemDeleteConfirmed(listOf(1L), approved = true)
        assertEquals(listOf(1L), confirmedIds)
        assertNotNull(vm.uiState.value.pendingDeleteRequest)
        assertEquals(secondToken, vm.uiState.value.pendingDeleteRequest?.intentSender)

        vm.onSystemDeleteConfirmed(listOf(2L), approved = false)
        assertEquals("Deletion cancelled", vm.uiState.value.actionMessage)

        collector.cancel()
    }

    private fun fakeLyricsRepo(): LyricsRepository = object : LyricsRepository {
        override suspend fun loadLyricsForSong(song: Song): LyricsData? = null
        override suspend fun refreshLyricsForSong(song: Song) = AppResult.Error("unused")
        override suspend fun importLrcFile(songId: Long, uriString: String) = AppResult.Error("unused")
        override suspend fun saveManualLyrics(songId: Long, rawText: String) = AppResult.Error("unused")
        override suspend fun searchOnlineLyrics(song: Song, titleQuery: String, artistQuery: String) =
            AppResult.Success(emptyList<LyricsSearchCandidate>())
        override suspend fun saveManualCandidate(song: Song, candidate: LyricsSearchCandidate) = AppResult.Error("unused")
        override suspend fun fetchOnlineLyrics(song: Song, customQuery: String?) = AppResult.Error("unused")
        override suspend fun prefetchForSong(song: Song) = Unit
        override suspend fun clearLyricsCache() = 0
        override fun observeSongIdsWithLyrics() = flowOf(emptySet<Long>())
        override fun observeBatchProgress() = flowOf(LyricsBatchProgress())
        override fun startBatchFetch() = Unit
        override fun pauseBatchFetch() = Unit
        override fun resumeBatchFetch() = Unit
        override fun cancelBatchFetch() = Unit
    }

    private fun fakePlaybackRepo(): PlaybackRepository = object : PlaybackRepository {
        override val playbackState: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        override val decoderDiagnostics: Flow<DecoderDiagnostics> = emptyFlow()
        override val isServiceActive: Flow<Boolean> = flowOf(false)
        override fun observeAccuratePosition(intervalMs: Long): Flow<Long> = emptyFlow()
        override fun playSongs(songs: List<Song>, startIndex: Int) = Unit
        override fun playNext(songs: List<Song>) = Unit
        override fun addToQueue(songs: List<Song>) = Unit
        override fun removeFromQueue(index: Int) = Unit
        override fun moveQueueItem(fromIndex: Int, toIndex: Int) = Unit
        override fun clearQueue() = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun skipToQueueIndex(index: Int) = Unit
        override fun toggleShuffle() = Unit
        override fun setRepeatMode(mode: RepeatMode) = Unit
        override fun cycleRepeatMode() = Unit
        override fun setPlaybackSpeed(speed: Float) = Unit
        override fun setPitch(pitch: Float) = Unit
        override fun setSleepTimer(durationMs: Long?) = Unit
        override fun playExternalUri(uriString: String, displayTitle: String?) = Unit
        override fun clearError() = Unit
    }

    private fun fakePlaylistRepo(): PlaylistRepository = object : PlaylistRepository {
        override fun observePlaylists() = flowOf(emptyList<Playlist>())
        override fun observePlaylistSongs(playlistId: Long) = flowOf(emptyList<Song>())
        override suspend fun createPlaylist(name: String, songIds: List<Long>) = AppResult.Success(1L)
        override suspend fun createSmartPlaylist(name: String, rule: SmartPlaylistRule) = AppResult.Success(1L)
        override suspend fun renamePlaylist(playlistId: Long, newName: String) = AppResult.Success(Unit)
        override suspend fun deletePlaylist(playlistId: Long) = AppResult.Success(Unit)
        override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) = AppResult.Success(Unit)
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) = AppResult.Success(Unit)
        override suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>) = AppResult.Success(Unit)
        override suspend fun importM3uPlaylist(uriString: String, playlistName: String) = AppResult.Success(1L)
        override suspend fun exportM3uPlaylist(playlistId: Long, destinationUriString: String) = AppResult.Success(0)
    }

    private fun fakePrefsRepo(): PreferencesRepository = object : PreferencesRepository {
        override val appearancePreferences = flowOf(AppearancePreferences())
        override val playbackPreferences = flowOf(PlaybackPreferences())
        override val excludedFolders = flowOf(emptySet<String>())
        override val safTreeUris = flowOf(emptySet<String>())
        override val songSortOrder = flowOf(SortOrder.TITLE_ASC)
        override suspend fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences) = Unit
        override suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) = Unit
        override suspend fun setExcludedFolders(folders: Set<String>) = Unit
        override suspend fun addSafTreeUri(uri: String) = Unit
        override suspend fun removeSafTreeUri(uri: String) = Unit
        override suspend fun setSongSortOrder(sortOrder: SortOrder) = Unit
        override suspend fun resetAllPreferences() = Unit
    }
}
