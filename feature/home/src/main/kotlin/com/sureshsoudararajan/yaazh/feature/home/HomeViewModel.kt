package com.sureshsoudararajan.yaazh.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.HomeSection
import com.sureshsoudararajan.yaazh.core.model.LyricsBatchProgress
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val visibleSections: List<HomeSection> = HomeSection.entries,
    val recentlyPlayed: List<Song> = emptyList(),
    val recentlyAdded: List<Song> = emptyList(),
    val mostPlayed: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val recentPlaylists: List<Playlist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val totalSongCount: Int = 0,
    val scanProgress: ScanProgress = ScanProgress(),
    val lyricsBatchProgress: LyricsBatchProgress = LyricsBatchProgress(),
    val showOnlineLyricsPrompt: Boolean = false,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val lyricsRepository: LyricsRepository,
    private val playbackRepository: PlaybackRepository,
    playlistRepository: PlaylistRepository,
    private val preferencesRepository: PreferencesRepository,
    dispatchers: DispatcherProvider,
) : ViewModel() {

    private val showOnlineLyricsPromptFlow = MutableStateFlow(false)

    private val librarySnapshot = combine(
        libraryRepository.observeRecentlyPlayed(12),
        libraryRepository.observeRecentlyAdded(12),
        libraryRepository.observeMostPlayed(12),
        libraryRepository.observeFavorites(),
        libraryRepository.observeSongCount(),
    ) { recPlayed, recAdded, mostPlayed, favs, totalCount ->
        LibraryBuckets(recPlayed, recAdded, mostPlayed, favs.take(12), totalCount)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        preferencesRepository.appearancePreferences,
        librarySnapshot,
        playlistRepository.observePlaylists(),
        libraryRepository.observeAlbums(),
        libraryRepository.observeArtists(),
        libraryRepository.observeScanProgress(),
        lyricsRepository.observeBatchProgress(),
        showOnlineLyricsPromptFlow,
    ) { values ->
        val appearance = values[0] as com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
        val buckets = values[1] as LibraryBuckets
        @Suppress("UNCHECKED_CAST")
        val playlists = values[2] as List<Playlist>
        @Suppress("UNCHECKED_CAST")
        val albums = values[3] as List<Album>
        @Suppress("UNCHECKED_CAST")
        val artists = values[4] as List<Artist>
        val scan = values[5] as ScanProgress
        val batchLyrics = values[6] as LyricsBatchProgress
        val showLyricsPrompt = values[7] as Boolean

        HomeUiState(
            visibleSections = appearance.visibleHomeSections,
            recentlyPlayed = buckets.recentlyPlayed,
            recentlyAdded = buckets.recentlyAdded,
            mostPlayed = buckets.mostPlayed,
            favorites = buckets.favorites,
            recentPlaylists = playlists.take(8),
            albums = albums.take(10),
            artists = artists.take(10),
            totalSongCount = buckets.totalCount,
            scanProgress = scan,
            lyricsBatchProgress = batchLyrics,
            showOnlineLyricsPrompt = showLyricsPrompt,
        )
    }.flowOn(dispatchers.default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun scanLibrary() {
        viewModelScope.launch {
            libraryRepository.scanLibrary(forceRebuild = false)
        }
    }

    fun fetchLibraryLyrics() {
        val current = uiState.value.lyricsBatchProgress
        if (current.isRunning) {
            if (current.isPaused) lyricsRepository.resumeBatchFetch() else lyricsRepository.pauseBatchFetch()
            return
        }
        viewModelScope.launch {
            val prefs = preferencesRepository.playbackPreferences.first()
            if (prefs.fetchLyricsOnline) {
                lyricsRepository.startBatchFetch()
            } else {
                showOnlineLyricsPromptFlow.value = true
            }
        }
    }

    fun confirmOnlineLyricsFetch() {
        showOnlineLyricsPromptFlow.value = false
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(fetchLyricsOnline = true) }
            lyricsRepository.startBatchFetch()
        }
    }

    fun dismissOnlineLyricsPrompt() {
        showOnlineLyricsPromptFlow.value = false
    }

    fun pauseBatchLyricsFetch() = lyricsRepository.pauseBatchFetch()
    fun resumeBatchLyricsFetch() = lyricsRepository.resumeBatchFetch()
    fun cancelBatchLyricsFetch() = lyricsRepository.cancelBatchFetch()

    fun playSongs(songs: List<Song>, startIndex: Int = 0) {
        playbackRepository.playSongs(songs, startIndex)
    }

    fun shuffleAll() {
        viewModelScope.launch {
            val all = libraryRepository.observeSongs().first()
            if (all.isNotEmpty()) {
                playbackRepository.playSongs(all.shuffled(), 0)
            }
        }
    }

    fun togglePlayPause() = playbackRepository.togglePlayPause()

    private data class LibraryBuckets(
        val recentlyPlayed: List<Song>,
        val recentlyAdded: List<Song>,
        val mostPlayed: List<Song>,
        val favorites: List<Song>,
        val totalCount: Int,
    )
}
