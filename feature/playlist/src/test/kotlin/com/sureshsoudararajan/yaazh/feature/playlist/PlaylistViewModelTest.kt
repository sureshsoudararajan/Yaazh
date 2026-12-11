package com.sureshsoudararajan.yaazh.feature.playlist

import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.FolderItem
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.PlaybackStats
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistType
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.DeleteSongsResult
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModelTest {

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
    fun `playlist selection reordering export and delete update uiState accurately`() = runTest {
        val playlistsFlow = MutableStateFlow(listOf(Playlist(id = 10L, name = "Road Trip", songCount = 2)))
        val playlistSongs = listOf(
            Song(id = 1L, title = "A", artist = "Art", album = "Alb", contentUri = "content://1"),
            Song(id = 2L, title = "B", artist = "Art", album = "Alb", contentUri = "content://2"),
        )
        var reorderedIds: List<Long>? = null
        var deletedId: Long? = null

        val vm = PlaylistViewModel(
            playlistRepository = object : PlaylistRepository {
                override fun observePlaylists() = playlistsFlow
                override fun observePlaylistSongs(playlistId: Long) =
                    if (playlistId == 10L) flowOf(playlistSongs) else flowOf(emptyList())
                override suspend fun createPlaylist(name: String, songIds: List<Long>) = AppResult.Success(11L)
                override suspend fun createSmartPlaylist(name: String, rule: SmartPlaylistRule) = AppResult.Success(12L)
                override suspend fun renamePlaylist(playlistId: Long, newName: String) = AppResult.Success(Unit)
                override suspend fun deletePlaylist(playlistId: Long): AppResult<Unit> {
                    deletedId = playlistId
                    playlistsFlow.value = emptyList()
                    return AppResult.Success(Unit)
                }
                override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) = AppResult.Success(Unit)
                override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) = AppResult.Success(Unit)
                override suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>): AppResult<Unit> {
                    reorderedIds = orderedSongIds
                    return AppResult.Success(Unit)
                }
                override suspend fun importM3uPlaylist(uriString: String, playlistName: String) = AppResult.Success(13L)
                override suspend fun exportM3uPlaylist(playlistId: Long, destinationUriString: String) = AppResult.Success(2)
            },
            libraryRepository = fakeLibraryRepo(),
            playbackRepository = fakePlaybackRepo(),
        )

        val collector = backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }

        vm.openPlaylist(10L)
        assertEquals(10L, vm.uiState.value.selectedPlaylist?.id)
        assertEquals(listOf(1L, 2L), vm.uiState.value.selectedPlaylistSongs.map { it.id })

        vm.moveSong(10L, fromIndex = 0, toIndex = 1)
        assertEquals(listOf(2L, 1L), reorderedIds)

        vm.exportM3u(10L, "content://doc/road.m3u8")
        assertEquals("Exported 2 songs to M3U8", vm.uiState.value.message)

        vm.createSmartPlaylist("Favs", SmartPlaylistType.MOST_PLAYED)
        assertEquals("Created smart playlist \"Favs\"", vm.uiState.value.message)

        vm.deletePlaylist(10L)
        assertEquals(10L, deletedId)
        assertNull(vm.uiState.value.selectedPlaylist)
        assertEquals("Playlist deleted", vm.uiState.value.message)

        collector.cancel()
    }

    private fun fakeLibraryRepo(): LibraryRepository = object : LibraryRepository {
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
        override suspend fun deleteSongs(songIds: List<Long>) = DeleteSongsResult.Deleted(0)
        override suspend fun confirmSongsDeleted(songIds: List<Long>) = 0
        override suspend fun findDuplicates() = emptyList<List<Song>>()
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
}
