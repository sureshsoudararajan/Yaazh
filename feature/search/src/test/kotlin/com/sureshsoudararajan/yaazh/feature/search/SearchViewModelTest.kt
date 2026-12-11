package com.sureshsoudararajan.yaazh.feature.search

import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchResults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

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
    fun `filters by audio format, applies sort order, and saves only non-blank queries`() = runBlocking {
        val flacShort = Song(
            id = 1L,
            title = "Beta",
            artist = "Artist A",
            album = "Album",
            durationMs = 100_000L,
            contentUri = "content://1",
            audioFormat = AudioFormat.FLAC,
        )
        val flacLong = Song(
            id = 2L,
            title = "Alpha",
            artist = "Artist B",
            album = "Album",
            durationMs = 300_000L,
            contentUri = "content://2",
            audioFormat = AudioFormat.FLAC,
        )
        val mp3Track = Song(
            id = 3L,
            title = "Gamma",
            artist = "Artist C",
            album = "Album",
            durationMs = 200_000L,
            contentUri = "content://3",
            audioFormat = AudioFormat.MP3,
        )
        val savedQueries = mutableListOf<String>()

        val vm = SearchViewModel(
            searchRepository = object : SearchRepository {
                override fun search(query: String): Flow<SearchResults> =
                    flowOf(SearchResults(songs = listOf(flacShort, flacLong, mp3Track)))
                override fun observeRecentSearches() = flowOf(emptyList<String>())
                override suspend fun saveSearchQuery(query: String) {
                    savedQueries.add(query)
                }
                override suspend fun deleteSearchQuery(query: String) = Unit
                override suspend fun clearSearchHistory() = Unit
            },
            playbackRepository = fakePlaybackRepo(),
        )

        vm.submitQuery("   ")
        vm.submitQuery("Carnatic")
        assertEquals(listOf("Carnatic"), savedQueries)

        vm.setFormatFilter(AudioFormat.FLAC.displayName)
        vm.setSortOrder(SortOrder.DURATION_DESC)

        val state = withTimeout(3_000L) {
            vm.uiState.first {
                it.query == "Carnatic" &&
                    it.formatFilter == AudioFormat.FLAC.displayName &&
                    it.sortOrder == SortOrder.DURATION_DESC &&
                    it.results.songs.size == 2
            }
        }
        assertEquals(listOf(2L, 1L), state.results.songs.map { it.id })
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
